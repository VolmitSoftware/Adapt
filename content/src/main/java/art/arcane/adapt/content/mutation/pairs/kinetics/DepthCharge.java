package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.kinetics.KineticsMeteorCadence;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Seaborne, first ability: dives cut through water, and an underwater smash throws a wider burst. */
public final class DepthCharge extends PairAbility<DepthCharge.Config> {
  private static final Id CUE_DIVE = Id.adapt("kinetics/depth_dive");
  private static final Id CUE_CHARGE = Id.adapt("kinetics/depth_charge");
  private static final int SURFACE_REACH = 8;
  private static final long DIVE_GAP_MILLIS = 1_000L;
  private final Map<UUID, Dive> dives = playerState();

  public DepthCharge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("conduit"));
    requires(KineticsWindburst.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusScaleByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef p = e.player();
    if (!p.isInWater() || !KineticsMeteorCadence.holdsDive(p) || e.to().y() >= e.from().y() || !ItemKinds.isMace(p.inventory().mainHand())
        || getActiveLevel(p) <= 0 || KineticsKit.learned(KineticsMeteorCadence.ID, p) <= 0) {
      return;
    }
    Vec3 velocity = p.velocity();
    if (velocity.y() > -getConfig().diveSpeed) {
      MotionPush.velocity(p, new Vec3(velocity.x(), -getConfig().diveSpeed, velocity.z()));
    }
    if (p.ticksLived() % 2 == 0) {
      cue(p, KineticsKit.cue(CUE_DIVE, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    }
    long now = System.currentTimeMillis();
    Dive dive = dives.get(p.uuid());
    double top = dive != null && now - dive.at() <= DIVE_GAP_MILLIS ? dive.top() : e.from().y();
    dives.put(p.uuid(), new Dive(top, now));
  }

  /**
   * Water resets the fall distance every tick, so the game never lets a mace smash land underwater. A dive deep enough
   * carries the smash instead, its depth counting as the fall.
   */
  @Handle(priority = EventPriority.LOW)
  public void dive(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }
    Dive dive = dives.remove(p.uuid());
    if (dive == null || e.originalResult() || e.result() != UseResult.DEFAULT || !p.isInWater() || getActiveLevel(p) <= 0
        || System.currentTimeMillis() - dive.at() > DIVE_GAP_MILLIS) {
      return;
    }
    double depth = dive.top() - p.location().y();
    if (depth >= getConfig().smashDepth) {
      p.setFallDistance((float) Math.max(p.fallDistance(), depth));
      e.setResult(UseResult.ALLOW);
    }
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && p.isInWater() && getActiveLevel(p) > 0 && KineticsKit.learned(KineticsWindburst.ID, p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Loc origin = p.location();
    double radius = getConfig().burstRadius * byLevel(getConfig().radiusScaleByLevel, use.level());
    int thrown = 0;
    for (LivingRef foe : KineticsKit.foes(this, p, origin, radius, KineticsKit.MAX_CREATURES)) {
      Vec3 away = foe.location().position().subtract(origin.position());
      if (away.lengthSquared() < 1.0E-6D) {
        continue;
      }
      foe.setVelocity(foe.velocity().multiply(0.2D).add(away.normalize().multiply(getConfig().force)));
      thrown++;
    }
    if (thrown <= 0) {
      return Outcome.MISSED;
    }
    ShockPort.current().shock(origin, new ShockSpec(radius, getConfig().force, 8, p));
    cue(origin, new FxCue(CUE_CHARGE, KineticsKit.args(this).number("radius", radius).number("surface", surface(origin))
        .build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.gust(this, origin, 0.3D, radius, 10, Rgb.of(0x7FD0F0), FxKind.AESTHETIC, p);
      fx.particle(Particles.BUBBLE, 8, 0, 0.3D, 0, radius * 0.3D, 0.1D);
    });
    return Outcome.INSTANT;
  }

  /** How far above {@code origin} the water ends, or -1 when it runs deeper than the cue reaches. */
  private static double surface(Loc origin) {
    for (int up = 1; up <= SURFACE_REACH; up++) {
      if (!origin.world().blockAt(origin.blockX(), origin.blockY() + up, origin.blockZ()).isLiquid()) {
        return origin.blockY() + up - origin.y();
      }
    }
    return -1D;
  }

  @ConfigDescription("Meteor Cadence dives through water at full speed, and a smash underwater throws everything in a wider burst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as wide the underwater burst is at levels 1, 2 and 3.", impact = "Higher values throw mobs farther out.")
    double[] radiusScaleByLevel = {1.15D, 1.3D, 1.5D};
    @ConfigDoc(value = "Burst reach before scaling, in blocks; Windburst's reach.", impact = "Higher values throw mobs farther out.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Push of the underwater burst.", impact = "Higher values throw mobs farther.")
    double force = 1D;
    @ConfigDoc(value = "Downward speed a dive keeps in water, in blocks per tick.", impact = "Higher values sink faster.")
    double diveSpeed = 0.6D;
    @ConfigDoc(value = "Least depth a dive must sink before its smash lands underwater, in blocks.", impact = "Lower values let shallow dives smash.")
    double smashDepth = 2D;
  }

  private record Dive(double top, long at) {
  }
}
