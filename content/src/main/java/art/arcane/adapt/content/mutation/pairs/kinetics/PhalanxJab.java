package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.attribute.LegacyModifierKey;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Kinetics leading Blocking, third ability: holding a spear couched with a shield in the off hand is a phalanx stance.
 * The shield guards the front as if raised, through the raised-shield chain, and once per attack cooldown the spear
 * jabs the nearest hostile creature in reach, or a player who hit you lately. A landed jab widens the next Perfect
 * Guard window, timed from the jab as the spear comes back to guard.
 */
public final class PhalanxJab extends PairAbility<PhalanxJab.Config> {
  static final Id CUE = Id.adapt("kinetics/phalanx_jab");
  private static final LegacyModifierKey JAB_SHARE = LegacyModifierKey.of(Id.adapt("kinetics-phalanx-jab"));
  private static final Set<DamageCause> GUARDED = EnumSet.of(DamageCause.ENTITY_ATTACK, DamageCause.ENTITY_SWEEP_ATTACK,
      DamageCause.PROJECTILE);
  private static final Id WOOD_HIT = Id.minecraft("block.wood.hit");
  private static final Id SWEEP = Id.minecraft("entity.player.attack.sweep");
  private final Map<UUID, Stance> stances = playerState();

  public PhalanxJab(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_bars"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().guardBoost, 0), 2);
    statLore(v, Format.f(1D, 0), 3);
  }

  /** Couching the spear with a shield in the off hand starts the stance. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef p = e.player();
    if ((e.action() == InteractAction.RIGHT_CLICK_AIR || e.action() == InteractAction.RIGHT_CLICK_BLOCK)
        && getActiveLevel(p) > 0 && ItemKinds.isSpear(p.inventory().mainHand())
        && BlockingShields.isShield(p.inventory().offHand())) {
      watch(p);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef p) || !GUARDED.contains(e.cause()) || !couched(p)
        || getActiveLevel(p) <= 0) {
      return;
    }
    Stance stance = watch(p);
    ItemRef shield = p.inventory().offHand();
    if (!shieldReady(p, shield) || !BlockingShields.inFront(p, e.damager())) {
      return;
    }
    LivingRef striker = e.cause() != DamageCause.PROJECTILE && e.damager() instanceof LivingRef living ? living : null;
    if (!BlockingShields.blockAs(this, p, e, shield, Math.max(stance.couchedAt, stance.jabbedAt))) {
      return;
    }
    if (striker != null && ItemKinds.isAxe(striker.equipment(EquipmentSlot.MAIN_HAND))) {
      p.setCooldown(BlockingShields.SHIELD, Math.max(p.cooldownTicks(BlockingShields.SHIELD), getConfig().axeDisableTicks));
    }
    Vec3 toward = e.damager().location().position().subtract(p.location().position()).withY(0D);
    cue(p, new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).vector("direction", toward).build()),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, p, (FxEmitter fx) -> fx.dustBurst(SkillMaterial.BLOCKING_GLASS, 4, 0.2D, 0.6F));
  }

  @Override
  public Outcome run(BlockUse use) {
    Jab jab = context(Jab.class);
    if (jab == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    LivingRef target = jab.target();
    double share = byLevel(getConfig().shareByLevel, use.level());
    if (target instanceof PlayerRef) {
      share = Math.min(share, getConfig().playerShare);
    }
    boolean scaled = JAB_SHARE.setTransient(p, Attributes.ATTACK_DAMAGE, share - 1D, AttributeOperation.ADD_MULTIPLIED_TOTAL);
    boolean hit;
    try {
      hit = p.attack(target);
    } finally {
      if (scaled) {
        JAB_SHARE.remove(p, Attributes.ATTACK_DAMAGE);
      }
    }
    if (!hit) {
      return Outcome.MISSED;
    }
    jab.stance().jabbedAt = System.currentTimeMillis();
    jab.stance().jabTick = AdaptApi.clock().tick();
    BlockingPerfectGuard perfect = PairAbility.owned(BlockingPerfectGuard.ID, BlockingPerfectGuard.class);
    if (perfect != null) {
      perfect.extendWindow(p, getConfig().guardBoost, getConfig().guardBoostTicks);
    }
    Loc hand = FxAnchors.hand(p, Hand.MAIN_HAND);
    Loc contact = FxAnchors.contact(target, p.location());
    cue(contact, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0)
            .vector("from", hand.position().subtract(contact.position())).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.KINETICS_AIR, 5, 0.15D, 0.6F)
            .chord(WOOD_HIT, 0.6F, 1.1F, SWEEP, 0.35F, 1.5F));
    return Outcome.QUIET;
  }

  /** A spear held in its couched charge with a shield in the off hand, read from the server's active item. */
  static boolean couched(PlayerRef p) {
    return p.isHandRaised() && ItemKinds.isSpear(p.activeItem()) && BlockingShields.isShield(p.inventory().offHand());
  }

  private Stance watch(PlayerRef p) {
    Stance stance = stances.get(p.uuid());
    if (stance != null && stance.task != null) {
      return stance;
    }
    Stance fresh = new Stance(System.currentTimeMillis());
    stances.put(p.uuid(), fresh);
    fresh.task = AdaptApi.scheduler().repeatEntity(p, () -> tick(p, fresh), 1L, 1L, () -> stances.remove(p.uuid(), fresh));
    return fresh;
  }

  private void tick(PlayerRef p, Stance stance) {
    if (!p.isOnline() || getActiveLevel(p) <= 0 || !couched(p)) {
      if (++stance.missed > getConfig().graceTicks) {
        end(p, stance);
      }
      return;
    }
    if (stance.missed > getConfig().graceTicks / 2) {
      stance.couchedAt = System.currentTimeMillis();
    }
    stance.missed = 0;
    long now = AdaptApi.clock().tick();
    if (now - stance.jabTick < getConfig().minJabTicks || p.attackStrength() < getConfig().fullCharge
        || !shieldReady(p, p.inventory().offHand())) {
      return;
    }
    LivingRef target = target(p);
    if (target != null) {
      fire(p, target, target.location(), false, new Jab(target, stance));
    }
  }

  private void end(PlayerRef p, Stance stance) {
    stances.remove(p.uuid(), stance);
    TaskHandle task = stance.task;
    if (task != null) {
      task.cancel();
    }
  }

  /** The nearest valid creature in the jab cone within spear reach, or null. */
  private @Nullable LivingRef target(PlayerRef p) {
    Loc at = p.location();
    Vec3 facing = at.direction().withY(0D);
    if (facing.lengthSquared() < 1.0E-6D) {
      return null;
    }
    Vec3 ahead = facing.normalize();
    double cone = Math.cos(Math.toRadians(getConfig().jabConeDegrees / 2D));
    double reach = p.hasAttribute(Attributes.ENTITY_INTERACTION_RANGE)
        ? Math.max(getConfig().spearReach, p.attributeValue(Attributes.ENTITY_INTERACTION_RANGE))
        : getConfig().spearReach;
    for (LivingRef foe : KineticsKit.foes(this, p, at, reach, getConfig().candidates)) {
      Vec3 toward = foe.location().position().subtract(at.position()).withY(0D);
      if (toward.lengthSquared() > 1.0E-6D && toward.normalize().dot(ahead) >= cone && !TargetRules.isAlly(p, foe)
          && (hostile(foe) || attacker(p, foe)) && p.hasLineOfSight(foe)) {
        return foe;
      }
    }
    return null;
  }

  private boolean attacker(PlayerRef p, LivingRef foe) {
    return foe instanceof PlayerRef && CombatTag.hitBy(p, foe, getConfig().recentAttackerMillis);
  }

  /** A monster or enemy nobody tamed; animals, villagers, pets and players never are. */
  private static boolean hostile(LivingRef living) {
    return !(living instanceof PlayerRef) && living.tameOwner() == null
        && (living.has(EntityTrait.MONSTER) || living.has(EntityTrait.ENEMY));
  }

  /** An axe has not disabled the shield and it is not on its last durability point. */
  private static boolean shieldReady(PlayerRef p, ItemRef shield) {
    return BlockingShields.isShield(shield) && !p.hasCooldown(BlockingShields.SHIELD) && !p.hasCooldown(shield.type())
        && (shield.isUnbreakable() || shield.maxDamage() - shield.damage() > 1);
  }

  /** One player's stance: when the couch began, the last jab, and the task that watches it. */
  private static final class Stance {
    private long couchedAt;
    private long jabbedAt;
    private long jabTick = Long.MIN_VALUE / 2;
    private int missed;
    private @Nullable TaskHandle task;

    private Stance(long couchedAt) {
      this.couchedAt = couchedAt;
    }
  }

  private record Jab(LivingRef target, Stance stance) {
  }

  @ConfigDescription("Hold your spear couched with a shield in your off hand. The shield guards your front by itself and the spear jabs the nearest foe in reach.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Jab damage as a share of a full spear hit at levels 1, 2 and 3.", impact = "Higher values make the jabs hit harder.")
    double[] shareByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Most share of a full spear hit a jab deals to a player.", impact = "Higher values make jabs hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "How much a landed jab widens your next Perfect Guard window, as a share of it.", impact = "Higher values make Perfect Guards easier after a jab.")
    double guardBoost = 0.5D;
    @ConfigDoc(value = "How long the widened Perfect Guard window lasts after a jab, in ticks.", impact = "Higher values keep the wider window longer.")
    int guardBoostTicks = 20;
    @ConfigDoc(value = "Width of the cone the spear jabs into, in degrees.", impact = "Higher values jab creatures more to the side.")
    double jabConeDegrees = 90D;
    @ConfigDoc(value = "Spear reach for a jab, in blocks; a longer interaction reach counts instead.", impact = "Higher values jab creatures farther away.")
    double spearReach = 4.5D;
    @ConfigDoc(value = "Attack charge the spear must reach before it jabs, from 0 to 1; 1 is a full attack cooldown.", impact = "Lower values jab more often for less damage.")
    float fullCharge = 0.95F;
    @ConfigDoc(value = "Fewest ticks between two jabs, so a server that cannot read the attack charge still waits.", impact = "Higher values jab less often.")
    int minJabTicks = 10;
    @ConfigDoc(value = "How long a player who hit you stays a jab target, in milliseconds.", impact = "Higher values keep answering an attacker longer.")
    long recentAttackerMillis = 10_000L;
    @ConfigDoc(value = "How long an axe hit on the guard disables the shield, in ticks; vanilla's 5 seconds.", impact = "Higher values punish axes more.")
    int axeDisableTicks = 100;
    @ConfigDoc(value = "Ticks the stance may lapse before it ends, so a slipped tick does not drop it.", impact = "Higher values forgive short breaks.")
    int graceTicks = 4;
    @ConfigDoc(value = "Most creatures looked at for a jab target each tick.", impact = "Higher values look through bigger crowds.")
    int candidates = 8;
  }
}
