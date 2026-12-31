package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Axes, second ability: armor your fists take from a creature, and the armor your shred stacks strip,
 * is worn by you as plain armor points for the fight. A creature only loses so much to you, and your plunder fades
 * soon after you stop hitting. It is an attribute modifier, never items, so Glass Cannon still sees you unarmored.
 */
public final class BarkPlunder extends PairAbility<BarkPlunder.Config> {
  static final Id CUE = UnarmedDeclarations.cue("bark_plunder");
  private static final String HELD = "held";

  /** Player, then the armor they hold and when they last gained. */
  private final Map<UUID, Plunder> plunders = new ConcurrentHashMap<>();
  /** Attacker, then target, then how much that target has lost to them while the strip lasts. */
  private final Map<UUID, Map<UUID, Strip>> strips = new ConcurrentHashMap<>();
  private @Nullable Subscription shreds;

  public BarkPlunder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_wood"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().perHitByLevel, level), 1), 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    if (shreds == null) {
      shreds = SunderingCleave.onShred(this::shredded);
    }
  }

  @Override
  public void unregister() {
    if (shreds != null) {
      shreds.cancel();
      shreds = null;
    }
    for (Plunder plunder : plunders.values()) {
      plunder.stop();
    }
    plunders.clear();
    strips.clear();
    super.unregister();
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()
        || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !UnarmedKit.bareHanded(player) || !plunderable(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, target);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    forget(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    forget(e.player());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = context(LivingRef.class);
    PlayerRef player = use.player();
    if (target == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    double scale = target instanceof PlayerRef ? c.playerScale : 1D;
    Strip strip = strip(player, target);
    double armor = Math.max(0D, target.attributeValue(Attributes.ARMOR));
    double take = Double.isNaN(armor) ? 0D
        : Math.min(byLevel(c.perHitByLevel, level) * scale, Math.min(armor, (byLevel(c.perTargetCapByLevel, level) * scale) - strip.taken));
    if (take <= 0D && strip.stripped <= 0D) {
      return Outcome.MISSED;
    }
    strip.taken += Math.max(0D, take);
    strip.stripped += Math.max(0D, take);
    strip.until = AdaptApi.clock().tick() + ticks(c.stripMillis);
    AdaptAttributeService.get().applyTimed(target, getId().toString(), stripSlot(player), Attributes.ARMOR, -strip.stripped,
        AttributeOperation.ADD_VALUE, ticks(c.stripMillis));
    gain(player, target, Math.max(0D, take), level);
    return Outcome.QUIET;
  }

  /** Shred stacks the player landed with an axe or Knife-Hand count toward the same caps and give their armor. */
  private void shredded(PlayerRef attacker, LivingRef target, int before, int after, int cap, double armorRemoved) {
    int level = getActiveLevel(attacker);
    if (level <= 0 || armorRemoved <= 0D || !usable() || !requirementsMet(attacker) || !plunderable(attacker, target)) {
      return;
    }
    Config c = getConfig();
    double scale = target instanceof PlayerRef ? c.playerScale : 1D;
    Strip strip = strip(attacker, target);
    double take = Math.min(armorRemoved, (byLevel(c.perTargetCapByLevel, level) * scale) - strip.taken);
    strip.until = AdaptApi.clock().tick() + ticks(c.stripMillis);
    if (take > 0D) {
      strip.taken += take;
      gain(attacker, target, take, level);
    }
  }

  private boolean plunderable(PlayerRef player, LivingRef target) {
    return !target.uuid().equals(player.uuid()) && !target.has(EntityTrait.ARMOR_STAND)
        && !player.uuid().equals(target.tameOwner()) && canDamageTarget(player, target);
  }

  /** The player's running strip on {@code target}; a new one once the last has run out. */
  private Strip strip(PlayerRef player, LivingRef target) {
    long now = AdaptApi.clock().tick();
    Map<UUID, Strip> mine = strips.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    mine.values().removeIf((Strip strip) -> strip.until < now);
    return mine.computeIfAbsent(target.uuid(), (UUID id) -> new Strip());
  }

  /** Adds {@code amount} to the player's plunder up to the held cap and restarts the fade. */
  private void gain(PlayerRef player, LivingRef from, double amount, int level) {
    Config c = getConfig();
    Plunder plunder = plunders.computeIfAbsent(player.uuid(), (UUID id) -> new Plunder());
    double before = plunder.held;
    plunder.held = Math.min(byLevel(c.capByLevel, level), plunder.held + amount);
    plunder.lastGain = AdaptApi.clock().tick();
    if (plunder.held > before) {
      AdaptAttributeService.get().apply(player, getId().toString(), HELD, Attributes.ARMOR, plunder.held, AttributeOperation.ADD_VALUE);
      show(player, from, plunder.held - before, plunder.held);
    }
    if (plunder.task == null && plunder.held > 0D) {
      plunder.task = AdaptApi.scheduler().repeatEntity(player, () -> fade(player), 20L, 20L, null);
    }
  }

  /** Once a second: after the hold without a gain the plunder loses its fade, and is gone at zero. */
  private void fade(PlayerRef player) {
    Plunder plunder = plunders.get(player.uuid());
    if (plunder == null) {
      return;
    }
    Config c = getConfig();
    if (AdaptApi.clock().tick() - plunder.lastGain < ticks(c.holdMillis)) {
      return;
    }
    plunder.held = Math.max(0D, plunder.held - c.decayPerSecond);
    if (plunder.held <= 0D) {
      forget(player);
      return;
    }
    AdaptAttributeService.get().apply(player, getId().toString(), HELD, Attributes.ARMOR, plunder.held, AttributeOperation.ADD_VALUE);
  }

  /** Lifts the player's plunder and their strips; the strips on others run out on their own. */
  private void forget(PlayerRef player) {
    Plunder plunder = plunders.remove(player.uuid());
    strips.remove(player.uuid());
    if (plunder != null) {
      plunder.stop();
      AdaptAttributeService.get().remove(player, getId().toString(), HELD, Attributes.ARMOR);
    }
  }

  /** Armor the player holds from this ability now; 0 without any. */
  double held(PlayerRef player) {
    Plunder plunder = plunders.get(player.uuid());
    return plunder == null ? 0D : plunder.held;
  }

  private static String stripSlot(PlayerRef attacker) {
    return "strip-" + attacker.uuid();
  }

  private static long ticks(long millis) {
    return Math.max(1L, millis / 50L);
  }

  /** Bark flakes peel off the struck side and drift to the player's chest; a soft leather equip under it. */
  private void show(PlayerRef player, LivingRef from, double gained, double held) {
    Loc contact = FxAnchors.contact(from, player.location());
    Vec3 chest = player.location().add(0D, FxAnchors.HAND_HEIGHT + 0.2D, 0D).position();
    Vec3 path = chest.subtract(contact.position());
    cue(contact, new FxCue(CUE, FxArgs.builder().vector("to", chest).number("gained", gained).number("held", held).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .trail(Particles.dust(SkillMaterial.AXES_BARK, 0.6F), path.x(), path.y(), path.z(), path.length(), 5)
            .particle(Particles.dust(SkillMaterial.UNARMED_LINEN, 0.5F), 2, path.x(), path.y(), path.z(), 0.2D, 0D)
            .sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.35F, 1.1F));
  }

  /** Armor one player holds and their fade task. */
  private static final class Plunder {
    private volatile double held;
    private volatile long lastGain;
    private @Nullable TaskHandle task;

    void stop() {
      if (task != null) {
        task.cancel();
        task = null;
      }
    }
  }

  /**
   * Armor one target has lost to one attacker, all of it and the part this ability's own modifier holds off (the rest
   * is shred), and the tick the strip runs out.
   */
  private static final class Strip {
    private volatile double taken;
    private volatile double stripped;
    private volatile long until;
  }

  @ConfigDescription("Armor your fists and shred stacks strip from creatures is yours for the fight, fading after it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor points one bare-hand hit takes at levels 1, 2 and 3.", impact = "Higher values armor you faster.")
    double[] perHitByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Most armor points you hold at levels 1, 2 and 3.", impact = "Higher values let you grow a thicker coat.")
    double[] capByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Most armor points one creature loses to you while its strip lasts, at levels 1, 2 and 3.", impact = "Higher values let one creature armor you more.")
    double[] perTargetCapByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Share of the take and the per-target cap that applies to players.", impact = "Higher values strip players harder.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Milliseconds a target's armor stays taken after your last hit on it.", impact = "Higher values keep targets stripped longer.")
    long stripMillis = 6_000L;
    @ConfigDoc(value = "Milliseconds without a gain before your plunder starts to fade.", impact = "Higher values keep the armor longer between fights.")
    long holdMillis = 4_000L;
    @ConfigDoc(value = "Armor points your plunder loses each second once it fades.", impact = "Higher values strip it away faster.")
    double decayPerSecond = 1D;
  }
}
