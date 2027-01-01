package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsDeadZone;
import art.arcane.adapt.content.adaptation.kinetics.KineticsShockwave;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Kinetics leading Rift, second ability: a creature a mace smash or a Dead Zone shove throws blinks away along the
 * throw instead of sliding, as far as the way is clear.
 */
public final class VoidShove extends PairAbility<VoidShove.Config> {
  private static final Id CUE = Id.adapt("kinetics/void_shove");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final int REMEMBERED = 256;

  private final Map<UUID, Long> shoved = new ConcurrentHashMap<>();

  public VoidShove(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_flower"));
    KineticsKit.onSmash(getId(), this::smashed);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().slowTicks / 20D, 1), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || !(e.damager() instanceof LivingRef mob) || mob instanceof PlayerRef
        || getActiveLevel(p) <= 0) {
      return;
    }
    KineticsDeadZone zone = owned(KineticsDeadZone.ID, KineticsDeadZone.class);
    if (zone != null && zone.shoved(p, mob)) {
      AdaptApi.scheduler().runEntity(p, () -> shove(p, mob, AdaptApi.clock().tick()), getConfig().settleTicks);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef mob = context(LivingRef.class);
    PlayerRef p = use.player();
    if (mob == null || mob instanceof PlayerRef || !mob.isValid() || mob.isDead() || TargetRules.isBoss(mob)
        || !TargetRules.movable(p, mob) || !canDamageTarget(p, mob)) {
      return Outcome.MISSED;
    }
    Loc from = mob.location();
    Loc to = farthestClear(mob, direction(p, mob), byLevel(getConfig().distanceByLevel, use.level()));
    if (to == null || !SafeTeleport.moveEntity(this, p, mob, to)) {
      return Outcome.MISSED;
    }
    mob.addEffect(EffectInstance.of(SLOWNESS, getConfig().slowTicks, getConfig().slowAmplifier));
    Vec3 offset = to.position().subtract(from.position());
    cue(from.add(0D, mob.height() * 0.5D, 0D), new FxCue(CUE, KineticsKit.args(this).number("dx", offset.x())
        .number("dy", offset.y()).number("dz", offset.z()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
        .burst(Particles.REVERSE_PORTAL, 8, 0.4D)
        .line(Particles.PORTAL, offset.x(), offset.y(), offset.z(), 10)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.35F, 1.2F));
    return Outcome.QUIET;
  }

  private void smashed(PlayerRef p, Loc at) {
    if (getActiveLevel(p) <= 0) {
      return;
    }
    long since = AdaptApi.clock().tick();
    AdaptApi.scheduler().runEntity(p, () -> sweep(p, at, since), getConfig().settleTicks);
  }

  /** Every creature this player's smash threw since {@code since}, each moved once. */
  private void sweep(PlayerRef p, Loc at, long since) {
    double reach = getConfig().sweepRadius;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), reach, reach, reach),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef mob = (LivingRef) entity;
      KineticsShockwave.Thrown thrown = KineticsShockwave.thrown(mob.uuid());
      if (thrown != null && thrown.thrower().equals(p.uuid()) && thrown.tick() >= since) {
        shove(p, mob, thrown.tick());
      }
    }
  }

  private void shove(PlayerRef p, LivingRef mob, long thrownAt) {
    if (shoved.size() >= REMEMBERED) {
      shoved.clear();
    }
    Long before = shoved.put(mob.uuid(), thrownAt);
    if (before == null || before != thrownAt) {
      fire(p, mob, mob.location(), false, mob);
    }
  }

  /** The way the creature was thrown, else straight away from the player. */
  private Vec3 direction(PlayerRef p, LivingRef mob) {
    Vec3 thrown = mob.velocity().withY(0D);
    if (thrown.lengthSquared() > getConfig().minThrowSpeed * getConfig().minThrowSpeed) {
      return thrown.normalize();
    }
    Vec3 away = mob.location().position().subtract(p.location().position()).withY(0D);
    return away.lengthSquared() > 1.0E-6D ? away.normalize() : p.eyeLocation().direction().withY(0D).normalize();
  }

  /** The last spot along the line, up to {@code distance} out, before something blocks the creature's body. */
  private @Nullable Loc farthestClear(LivingRef mob, Vec3 direction, double distance) {
    Loc from = mob.location();
    double step = Math.max(0.1D, getConfig().stepBlocks);
    Loc last = null;
    for (int i = 1; i * step <= distance; i++) {
      Loc candidate = from.add(direction.multiply(i * step));
      if (!RiftBlinkPath.isSafeDestination(candidate, mob.height())) {
        break;
      }
      last = candidate;
    }
    return last;
  }

  @ConfigDescription("Creatures a mace smash or a Dead Zone shove throws blink away along the throw as far as the way is clear, and arrive slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a thrown creature blinks at levels 1, 2 and 3, in blocks.", impact = "Higher values send creatures further.")
    double[] distanceByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "How long the arrival slows the creature, in ticks.", impact = "Higher values keep creatures slow longer.")
    int slowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on arrival, 1 being Slowness II.", impact = "Higher values slow creatures more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Distance between the points tested along the line, in blocks.", impact = "Higher values test fewer points and risk skipping thin walls.")
    double stepBlocks = 0.5D;
    @ConfigDoc(value = "Ticks the throw gets to set the creature's speed before the blink, so the blink replaces the slide.", impact = "Higher values wait longer before blinking.")
    long settleTicks = 2L;
    @ConfigDoc(value = "Reach around a smash that is searched for thrown creatures, in blocks.", impact = "Higher values catch creatures thrown from further out.")
    double sweepRadius = 16D;
    @ConfigDoc(value = "Slowest level speed that still counts as a throw direction, in blocks per tick.", impact = "Higher values fall back to straight away from you more often.")
    double minThrowSpeed = 0.05D;
  }
}
