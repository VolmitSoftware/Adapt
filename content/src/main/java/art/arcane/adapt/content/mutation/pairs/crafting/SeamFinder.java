package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.GlowLayer;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.mutation.pairs.CombatMath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Discovery, second ability: a creature Omniscience's readout has rested on for a moment is studied,
 * and the next hit on it with a weapon you crafted, or an arrow from a bow you crafted, ignores its armor and lands as
 * a critical. Players lose only part of their armor and take no forced critical.
 */
public final class SeamFinder extends PairAbility<SeamFinder.Config> {
  private static final GlowLayer STUDY = new GlowLayer(Id.adapt("glow/crafting_seam_finder"), 430);
  private static final DataKey<UUID> SHOT = DataKey.adapt("seam_finder_shot", DataCodecs.UUID_STRING);
  private static final Id STUDIED = Id.minecraft("item.book.page_turn");
  private static final Id CRACK = Id.minecraft("item.shield.break");

  /** Per player: the creature they studied last and when the study was last confirmed. */
  private final Map<UUID, Study> studies = playerState();
  /** Per player, then per target: when the target may next take a seam hit. */
  private final Map<UUID, Map<UUID, Long>> spacing = playerState();
  private Subscription reads = Subscription.NONE;

  public SeamFinder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    requires(Omniscience.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().studyTicks / 20D, 1) + "s", 1);
    statLore(v, Format.pc(byLevel(getConfig().playerArmorIgnoreByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().spacingMillisByLevel, level) / 1000D, 0) + "s", 3);
  }

  @Override
  protected void onRuntimeActivated() {
    reads = Omniscience.onRead(this::read);
  }

  @Override
  public void unregister() {
    reads.cancel();
    studies.clear();
    spacing.clear();
    super.unregister();
  }

  /** Omniscience's readout landed on {@code creature}: outline it for the player once the study completes. */
  private void read(PlayerRef player, LivingRef creature) {
    if (!isRuntimeRegistered() || getActiveLevel(player) <= 0) {
      return;
    }
    Study before = studies.get(player.uuid());
    long now = AdaptApi.clock().millis();
    boolean fresh = before == null || !before.target().equals(creature.uuid())
        || now - before.seenAt() > windowMillis();
    if (studied(player, creature, now) != null && fresh) {
      outline(player, creature);
    }
  }

  /** The player's live study of {@code target} at {@code now}, refreshed while the readout still rests on it. */
  @Nullable Study studied(PlayerRef player, LivingRef target, long now) {
    Omniscience omniscience = PairAbility.owned(Omniscience.ID, Omniscience.class);
    Omniscience.Focus focus = omniscience == null ? null : omniscience.focus(player);
    if (focus != null && focus.target().uuid().equals(target.uuid())
        && now - focus.sinceMillis() >= getConfig().studyTicks * 50L) {
      Study study = new Study(target.uuid(), now);
      studies.put(player.uuid(), study);
      return study;
    }
    Study held = studies.get(player.uuid());
    return held != null && held.target().equals(target.uuid()) && now - held.seenAt() <= windowMillis() ? held : null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    if (!e.isCancelled() && e.shooter() instanceof PlayerRef player && e.projectile() instanceof ProjectileRef
        && Forging.craftedBy(e.bow(), player) && getActiveLevel(player) > 0) {
      e.projectile().data().set(SHOT, player.uuid());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || AbilityDamage.dealing() || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    PlayerRef player = striker(e);
    if (player == null || player.uuid().equals(target.uuid()) || getActiveLevel(player) <= 0
        || !canDamageTarget(player, target)) {
      return;
    }
    long now = AdaptApi.clock().millis();
    Long open = spacing.getOrDefault(player.uuid(), Map.of()).get(target.uuid());
    if ((open != null && now < open) || studied(player, target, now) == null) {
      return;
    }
    fire(player, target, target.location(), false, new Seam(e, target));
  }

  /** The player behind a melee hit with their own crafted weapon, or behind an arrow from their own crafted bow. */
  private static @Nullable PlayerRef striker(EntityDamageByEntityEvent e) {
    EntityRef damager = e.damager();
    if (damager instanceof PlayerRef player) {
      return e.cause() == DamageCause.ENTITY_ATTACK && Forging.craftedBy(player.inventory().mainHand(), player)
          ? player : null;
    }
    if (damager instanceof ProjectileRef shot && shot.shooter() instanceof PlayerRef player) {
      UUID marked = shot.data().get(SHOT);
      return player.uuid().equals(marked) ? player : null;
    }
    return null;
  }

  @Override
  public Outcome run(BlockUse use) {
    Seam seam = context(Seam.class);
    if (seam == null || seam.event().isCancelled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = seam.target();
    EntityDamageByEntityEvent e = seam.event();
    boolean person = target instanceof PlayerRef;
    if (person) {
      CombatMath.pierce(e, byLevel(getConfig().playerArmorIgnoreByLevel, use.level()));
    } else {
      if (!e.isCritical()) {
        e.setDamage(e.damage() * getConfig().criticalMultiplier);
      }
      CombatMath.pierce(e, 1D);
    }
    long space = byLevel(getConfig().spacingMillisByLevel, use.level());
    spacing.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(target.uuid(), AdaptApi.clock().millis() + space);
    prune(player.uuid());
    HudStatus.cooldown(player, this, space);
    crack(player, target, !person);
    return Outcome.QUIET;
  }

  private void prune(UUID player) {
    Map<UUID, Long> held = spacing.get(player);
    if (held != null && held.size() > getConfig().spacingMemory) {
      long now = AdaptApi.clock().millis();
      held.values().removeIf((Long until) -> until <= now);
    }
  }

  private long windowMillis() {
    return getConfig().windowTicks * 50L;
  }

  /** The study completed: a chalk outline on the creature and a page turn, for the player alone. */
  private void outline(PlayerRef player, LivingRef creature) {
    FidelityKit.privateGlow(STUDY, player, creature, SkillMaterial.CRAFTING_COLD_IRON, getConfig().windowTicks);
    Loc at = FxAnchors.contact(creature, player.location());
    FxArgs args = FxArgs.builder().text("kind", "study").vector("target", at.position()).build();
    if (!CraftingPairCues.playOwn(this, player, new FxCue(CraftingPairCues.SEAM_FINDER, args), getConfig().studyCueTicks)) {
      Fx.now(this, at, FxPriority.AMBIENT, FxKind.AESTHETIC, player).only(player)
          .dustBurst(SkillMaterial.DISCOVERY_GLINT, getConfig().fallbackSpecks, 0.25D, 0.6F);
    }
    Fx.sound(this, player, player.location(), STUDIED, 0.4F, 1.2F, FxKind.AESTHETIC);
  }

  /** The seam opens: a cold-iron seam across the contact with brass chips and a low shield crack, seen by all. */
  private void crack(PlayerRef player, LivingRef target, boolean critical) {
    Loc at = FxAnchors.contact(target, player.location());
    FxArgs args = FxArgs.builder().text("kind", "hit").flag("critical", critical)
        .vector("direction", at.position().subtract(player.location().position()).withY(0D).normalize()).build();
    cue(at, new FxCue(CraftingPairCues.SEAM_FINDER, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.CRIT, getConfig().fallbackCrits, 0.25D)
            .dustBurst(SkillMaterial.CRAFTING_WARM_IRON, getConfig().fallbackSpecks, 0.15D, 0.6F)
            .sound(CRACK, 0.35F, 1.4F));
  }

  /** The creature last studied and when the study was last confirmed, in milliseconds. */
  record Study(UUID target, long seenAt) {
  }

  /** A hit the ability may open up: the event and its target. */
  private record Seam(EntityDamageByEntityEvent event, LivingRef target) {
  }

  @ConfigDescription("A creature Omniscience's readout rests on for a moment takes your next crafted weapon hit through its armor as a critical.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks the readout must rest on a creature before it is studied.", impact = "Higher values make the study take longer.")
    int studyTicks = 20;
    @ConfigDoc(value = "Ticks a study stays open after the readout last rested on the creature.", impact = "Higher values leave longer to land the hit.")
    int windowTicks = 120;
    @ConfigDoc(value = "Damage multiplier of the forced critical against creatures; a hit that is already critical is not raised again.", impact = "Higher values make the seam hit harder.")
    double criticalMultiplier = 1.5D;
    @ConfigDoc(value = "Share of a player's armor and toughness the hit ignores at levels 1, 2 and 3.", impact = "Higher values let the seam bite through more of a player's armor.")
    double[] playerArmorIgnoreByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Milliseconds before the same target can take another seam hit, at levels 1, 2 and 3.", impact = "Lower values let seam hits land more often on one target.")
    long[] spacingMillisByLevel = {6000L, 5000L, 4000L};
    @ConfigDoc(value = "Targets remembered per player before spent spacing is cleared.", impact = "Higher values keep more spacing entries between cleanups.")
    int spacingMemory = 32;
    @ConfigDoc(value = "Ticks the study mark draws on the player's own client.", impact = "Higher values keep the mark longer.")
    int studyCueTicks = 12;
    @ConfigDoc(value = "Dust specks in the plain-client effects.", impact = "Higher values draw more specks.")
    int fallbackSpecks = 4;
    @ConfigDoc(value = "Critical sparks in the plain-client hit.", impact = "Higher values draw more sparks.")
    int fallbackCrits = 6;
  }
}
