package art.arcane.adapt.engine.mutation.engine;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.event.SkillUnmutateEvent;
import art.arcane.adapt.api.internal.Presentation;
import art.arcane.adapt.api.item.CustomItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.LingeringSound;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.api.mutation.SoundPalette;
import art.arcane.adapt.client.protocol.HudGlyph;
import art.arcane.adapt.client.server.hud.AbilityGlyphs;
import art.arcane.adapt.engine.adaptation.BonusBlockBreaks;
import art.arcane.adapt.engine.item.AdaptItems;
import art.arcane.adapt.engine.mutation.MutatedSkill;
import art.arcane.adapt.engine.mutation.MutationEffects;
import art.arcane.adapt.engine.mutation.kit.Kits;
import art.arcane.adapt.engine.mutation.pair.PairRegistry;
import art.arcane.adapt.engine.mutation.sound.SoundStage;
import art.arcane.adapt.engine.mutation.upgrade.SkillUpgrades;
import art.arcane.adapt.engine.mutation.upgrade.UpgradeXp;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.tick.TickedObject;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.AdaptServer;
import art.arcane.adapt.engine.world.PlayerData;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.AdaptEvent;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.util.common.scheduling.Tasks;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs the mutation abilities. A signature fires from its own handlers through {@link #signature}; the engine checks
 * the player's level, the cooldown and the farm rule, runs it, and plays the pair's sounds once for that use unless the
 * outcome or the signature is quiet. An effect that pays out is skipped when the action that set it off was farmed,
 * and nothing a signature does while it runs can set off another signature of the same player. The pair's sounds,
 * like every cue a signature plays, cannot fail a run: a failed cue is logged and skipped, so a run that changed the
 * world always reaches its cooldown. A run that throws is a bug in its gameplay; the error goes on to the event bus and
 * the cooldown does not start.
 */
public final class MutationEngine extends TickedObject {
  private final Map<UUID, Map<String, Long>> readyAt = new ConcurrentHashMap<>();
  private final Set<UUID> running = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Map<String, Quote>> quotes = new ConcurrentHashMap<>();

  public MutationEngine() {
    super("mutations", UUID.randomUUID() + "-mutations", 1000);
  }

  public static MutationEngine current() {
    return AdaptCore.get().getAdaptServer().getSkillRegistry().getMutationEngine();
  }

  /** A signature's level for a player: their level in the ability holding its slot, 0 without the pair. */
  public static int signatureLevel(Signature<?> signature, PlayerData data) {
    SkillPair pair = signature.getSlot().pair();
    if (data == null || !data.getMutations().contains(pair)) {
      return 0;
    }
    PlayerSkillLine line = data.getSkillLineNullable(pair.key());
    return line == null ? 0 : Math.min(line.getAdaptationLevel(
        MutationAdaptation.id(pair, signature.getSlot().ability()).toString()), signature.getMaxLevel());
  }

  /** Ids of the signatures of every ability the player has learned; indexed as their learners. */
  public static Set<String> heldSignatures(PlayerData data) {
    List<SkillPair> mutations = data == null ? List.of() : data.getMutations();
    if (mutations.isEmpty()) {
      return Set.of();
    }
    PairRegistry claims = registry().getPairRegistry();
    Set<String> held = new HashSet<>();
    for (SkillPair mutation : mutations) {
      PlayerSkillLine line = data.getSkillLineNullable(mutation.key());
      if (line == null || line.getAdaptations().isEmpty()) {
        continue;
      }
      for (AbilitySlot ability : AbilitySlot.values()) {
        MutationSlot slot = new MutationSlot(mutation, ability);
        if (claims.signature(slot).isPresent()
            && line.getAdaptationLevel(MutationAdaptation.id(mutation, ability).toString()) > 0) {
          held.add(Signature.id(slot).toString());
        }
      }
    }
    return Set.copyOf(held);
  }

  /**
   * Runs {@code signature} for the player when they hold the ability it fills and it is ready. An effect that pays
   * out does not run when {@code farmed} or its target is farmed. True when it landed.
   */
  public boolean signature(Signature<?> signature, PlayerRef player, @Nullable EntityRef target, @Nullable Loc at,
                           boolean farmed) {
    return run(signature, player, target, at, farmed, false);
  }

  /**
   * As {@link #signature}, for an offer a platform may prepare several times for one job: a landed run replaces the
   * player's quote of this signature and spends nothing, and {@link #spendQuote} starts the cooldown once the job is
   * taken. A refused or missed run leaves no quote.
   */
  public boolean quote(Signature<?> signature, PlayerRef player, @Nullable EntityRef target, @Nullable Loc at,
                       boolean farmed) {
    dropQuote(signature, player);
    return run(signature, player, target, at, farmed, true);
  }

  /** Starts the cooldown and plays the cue of the player's quote of {@code signature}; false when there was none. */
  public boolean spendQuote(Signature<?> signature, PlayerRef player) {
    MutationAdaptation adaptation = adaptation(signature.getSlot());
    Map<String, Quote> held = quotes.get(player.uuid());
    Quote quote = adaptation == null || held == null ? null : held.remove(adaptation.getId().toString());
    if (quote == null) {
      return false;
    }
    mark(player, adaptation, adaptation.getCooldownMillis(quote.level()));
    if (quote.voiced()) {
      cue(player, adaptation, quote.cue());
    }
    return true;
  }

  public void dropQuote(Signature<?> signature, PlayerRef player) {
    MutationAdaptation adaptation = adaptation(signature.getSlot());
    Map<String, Quote> held = quotes.get(player.uuid());
    if (adaptation != null && held != null) {
      held.remove(adaptation.getId().toString());
    }
  }

  /** Whether {@link #signature} would run {@code signature} for the player now, farm rule aside. */
  public boolean ready(Signature<?> signature, PlayerRef player) {
    MutationAdaptation adaptation = held(signature, player);
    return adaptation != null && level(adaptation, player) > 0 && signature.usable() && ready(player, adaptation);
  }

  private boolean run(Signature<?> signature, PlayerRef player, @Nullable EntityRef target, @Nullable Loc at,
                      boolean farmed, boolean quote) {
    MutationAdaptation adaptation = held(signature, player);
    if (adaptation == null) {
      return false;
    }
    int level = level(adaptation, player);
    if (!signature.usable() || level <= 0 || !ready(player, adaptation)) {
      return false;
    }
    LivingRef living = target instanceof LivingRef candidate && candidate.isValid() && !candidate.isDead()
        && !candidate.uuid().equals(player.uuid()) ? candidate : null;
    if (signature.paysOut() && (farmed || (living != null && FarmRules.farmed(player, living)))) {
      return false;
    }
    BlockUse use = new BlockUse(player, adaptation, adaptation.getSlot(), level, living, at);
    Outcome outcome;
    running.add(player.uuid());
    try {
      outcome = signature.run(use);
    } finally {
      running.remove(player.uuid());
    }
    if (!outcome.landed()) {
      return false;
    }
    MutationCue cue = living != null ? MutationCue.FIGHT : MutationCue.WORK;
    boolean voiced = outcome.voiced() && !signature.quietVoice();
    if (quote) {
      quotes.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
          .put(adaptation.getId().toString(), new Quote(level, cue, voiced));
      return true;
    }
    mark(player, adaptation, adaptation.getCooldownMillis(level));
    if (!voiced) {
      return true;
    }
    Presentation.run(adaptation.getId() + " pair sound", () -> {
      if (cue(player, adaptation, cue) && outcome.lasts()) {
        EntityRef entity = outcome.lingerOn();
        LingeringSound sound = SkillUpgrades.SOUNDS.linger(palette(adaptation.getPair().lead()),
            SoundStage.following(adaptation, entity));
        Tasks.runEntity(entity, sound::stop, outcome.lastingTicks());
      }
    });
    return true;
  }

  /**
   * The ability {@code signature} fills when the player holds its pair, no mutation effect of theirs runs, and the
   * gesture being handled is not claimed by their main-hand item.
   */
  private @Nullable MutationAdaptation held(Signature<?> signature, PlayerRef player) {
    PlayerData data = data(player);
    if (data == null || running.contains(player.uuid()) || BonusBlockBreaks.isActive(player)
        || !data.getMutations().contains(signature.getSlot().pair())
        || claimedGesture(AdaptEventBus.dispatching(), player)) {
      return null;
    }
    MutationAdaptation adaptation = adaptation(signature.getSlot());
    return adaptation == null || adaptation.getSignature() != signature ? null : adaptation;
  }

  /**
   * Whether {@code event} is the player's own Swap Hands, sneak toggle, sneaking left click or sneaking scroll while
   * their main hand holds an item that {@linkplain CustomItem.Definition#claimsGestures claims gestures}. Swap Hands is
   * handled before the hands trade, so the main hand still holds the item the gesture was made with; a claiming item in
   * the off hand claims nothing.
   */
  static boolean claimedGesture(@Nullable AdaptEvent event, PlayerRef player) {
    if (!gesture(event, player)) {
      return false;
    }
    ItemRef held = player.inventory().mainHand();
    CustomItem.Definition<?> custom = AdaptItems.of(held);
    return custom != null && custom.claimsGestures(held);
  }

  private static boolean gesture(@Nullable AdaptEvent event, PlayerRef player) {
    if (event instanceof PlayerSwapHandItemsEvent || event instanceof PlayerToggleSneakEvent) {
      return ((PlayerEvent) event).player().uuid().equals(player.uuid());
    }
    if (event instanceof PlayerItemHeldEvent scroll) {
      return player.isSneaking() && scroll.player().uuid().equals(player.uuid());
    }
    if (event instanceof PlayerInteractEvent click) {
      return player.isSneaking() && click.player().uuid().equals(player.uuid())
          && (click.action() == InteractAction.LEFT_CLICK_AIR || click.action() == InteractAction.LEFT_CLICK_BLOCK);
    }
    return false;
  }

  private static int level(MutationAdaptation adaptation, PlayerRef player) {
    return player.isDead() ? adaptation.getActiveDeathLevel(player) : adaptation.getActiveLevel(player);
  }

  /** Returns whether the pair uses shared effects, including the lingering sound on a lasting ability. */
  private static boolean cue(PlayerRef player, MutationAdaptation adaptation, MutationCue cue) {
    SkillPair pair = adaptation.getPair();
    var lead = registry().getAnySkill(pair.lead());
    var partner = registry().getAnySkill(pair.partner());
    var first = Kits.of(lead);
    var second = Kits.of(partner);
    if (first.quietActivations() || second.quietActivations()) {
      return false;
    }
    if (SkillUpgrades.SOUNDS.cue(player.uuid(), adaptation.getId().toString(), first.sounds(), second.sounds(),
        cue, SoundStage.following(adaptation, player))) {
      Presentation.run("mutation crossing", () -> MutationEffects.activate(adaptation, player,
          lead.getColor(), partner.getColor(), cue));
    }
    return true;
  }

  /** The sounds of a registered skill's kit. */
  public static SoundPalette palette(Id skill) {
    return Kits.of(registry().getAnySkill(skill)).sounds();
  }

  private static @Nullable MutationAdaptation adaptation(MutationSlot slot) {
    MutatedSkill skill = registry().getMutatedSkill(slot.pair());
    return skill == null ? null : skill.getMutationAdaptation(slot.ability());
  }

  /** The mutated adaptation whose slot {@code signature} fills, or null before the registry is up. */
  public static @Nullable MutationAdaptation holder(Signature<?> signature) {
    AdaptCore core = AdaptCore.current();
    AdaptServer server = core == null ? null : core.getAdaptServer();
    if (server == null) {
      return null;
    }
    MutationAdaptation adaptation = adaptation(signature.getSlot());
    return adaptation != null && adaptation.getSignature() == signature ? adaptation : null;
  }

  private static SkillRegistry registry() {
    return AdaptCore.get().getAdaptServer().getSkillRegistry();
  }

  private static @Nullable PlayerData data(PlayerRef player) {
    AdaptServer server = AdaptCore.get().getAdaptServer();
    AdaptPlayer adaptPlayer = server == null ? null : server.getOnlineAdaptPlayer(player.uuid());
    return adaptPlayer == null || !adaptPlayer.isRuntimeReady() ? null : adaptPlayer.getData();
  }

  private boolean ready(PlayerRef player, MutationAdaptation adaptation) {
    Map<String, Long> times = readyAt.get(player.uuid());
    Long until = times == null ? null : times.get(adaptation.getId().toString());
    return until == null || System.currentTimeMillis() >= until;
  }

  private void mark(PlayerRef player, MutationAdaptation adaptation, long millis) {
    if (millis > 0L) {
      long now = System.currentTimeMillis();
      String key = adaptation.getId().toString();
      readyAt.compute(player.uuid(), (UUID ignored, Map<String, Long> times) -> {
        Map<String, Long> held = times == null ? new ConcurrentHashMap<>() : times;
        held.put(key, now + millis);
        return held;
      });
      AbilityGlyphs.cooldown(player.uuid(), adaptation, now, millis);
    }
  }

  /** A split mutation's abilities start ready again if the player merges the pair anew. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(SkillUnmutateEvent e) {
    Map<String, Quote> held = quotes.get(e.player().uuid());
    if (held != null) {
      for (AbilitySlot ability : AbilitySlot.values()) {
        held.remove(MutationAdaptation.id(e.pair(), ability).toString());
      }
    }
    Map<String, Long> times = readyAt.get(e.player().uuid());
    if (times == null) {
      return;
    }
    for (AbilitySlot ability : AbilitySlot.values()) {
      times.remove(MutationAdaptation.id(e.pair(), ability).toString());
      MutationAdaptation adaptation = adaptation(new MutationSlot(e.pair(), ability));
      if (adaptation != null) {
        AbilityGlyphs.clear(e.player().uuid(), adaptation, HudGlyph.COOLDOWN);
      }
    }
  }

  /** Running cooldowns outlast the quit so a relog does not reset them; every player's finished ones go. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    long now = System.currentTimeMillis();
    for (UUID player : readyAt.keySet()) {
      readyAt.computeIfPresent(player, (UUID ignored, Map<String, Long> times) -> {
        times.values().removeIf((Long until) -> until <= now);
        return times.isEmpty() ? null : times;
      });
    }
    running.remove(id);
    quotes.remove(id);
    UpgradeXp.forget(id);
  }

  /** A job's quotes end with the menu it was prepared in. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    quotes.remove(e.player().uuid());
  }

  /** A run held for a job until it is taken: the level it ran at, the cue it plays then and whether it plays one. */
  private record Quote(int level, MutationCue cue, boolean voiced) {
  }
}
