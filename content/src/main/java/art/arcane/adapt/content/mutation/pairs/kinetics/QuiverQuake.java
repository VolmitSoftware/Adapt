package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.projectile.Bolt;
import art.arcane.adapt.api.projectile.BoltPort;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.ProjectileSnapshot;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/** Kinetics leading Ranged, first ability: a smash throws arrows stuck in the ground back out at the nearest mobs. */
public final class QuiverQuake extends PairAbility<QuiverQuake.Config> {
  private static final Id CUE_QUAKE = Id.adapt("kinetics/quiver_quake");
  public QuiverQuake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bamboo"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().arrowsByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), p.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    double radius = byLevel(getConfig().radiusByLevel, use.level());
    Loc origin = p.location();
    List<LivingRef> foes = KineticsKit.foes(this, p, origin, radius + getConfig().aimRange, KineticsKit.MAX_CREATURES);
    if (foes.isEmpty()) {
      return Outcome.MISSED;
    }
    List<EntityRef> arrows = origin.world().entitiesIn(Box.around(origin.position(), radius, radius, radius),
        (EntityRef entity) -> entity instanceof ProjectileRef arrow && arrow.isInBlock() && arrow.isValid()
            && Id.minecraft("arrow").equals(arrow.type()));
    int cap = byLevel(getConfig().arrowsByLevel, use.level());
    int thrown = 0;
    for (EntityRef entity : arrows) {
      if (thrown >= cap) {
        break;
      }
      ProjectileRef arrow = (ProjectileRef) entity;
      Loc from = arrow.location().add(0D, 0.4D, 0D);
      LivingRef foe = KineticsKit.nearest(foes, from, null);
      if (foe == null) {
        break;
      }
      Vec3 aim = foe.location().add(0D, foe.height() * 0.5D, 0D).position().subtract(from.position());
      if (aim.lengthSquared() < 1.0E-6D) {
        continue;
      }
      ProjectileSnapshot snapshot = arrow.snapshot();
      ArrowPickup pickup = arrow.pickupRule();
      arrow.remove();
      snapshot.spawn(from, aim.normalize().multiply(getConfig().speed), p, (ProjectileRef relaunched) -> {
        RangedProjectiles.markCopy(relaunched);
        relaunched.setPickupRule(pickup);
        relaunched.setDamage(getConfig().damage);
        BoltPort.current().adopt(relaunched, BoltSpec.builder(AdaptIds.EntityStyles.BOLT)
            .trail(Id.adapt("fletch")).damage(getConfig().damage).build())
            .ifPresent((Bolt bolt) -> bolt.home(foe, 12.0D));
      });
      thrown++;
    }
    if (thrown <= 0) {
      return Outcome.MISSED;
    }
    ShockPort.current().shock(origin, new ShockSpec(radius, 0.6D, 5, p));
    cue(origin, new FxCue(CUE_QUAKE, KineticsKit.args(this).number("radius", radius).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> {
      MotionRigs.gust(this, origin, 0.3D, radius, 10, Rgb.of(0xE0D4BC), FxKind.AESTHETIC, p);
      MotionRigs.crack(this, origin, Math.min(1.4D, radius * 0.5D), 12, FxKind.AESTHETIC, p);
    });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A mace smash throws arrows stuck in the ground around you back out as live arrows at the nearest mobs.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach to the stuck arrows at levels 1, 2 and 3, in blocks.", impact = "Higher values gather arrows from farther away.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Most arrows thrown at levels 1, 2 and 3.", impact = "Higher values loose a bigger volley.")
    int[] arrowsByLevel = {4, 8, 12};
    @ConfigDoc(value = "Extra reach from the arrows to the mobs they fly at, in blocks.", impact = "Higher values aim at mobs farther away.")
    double aimRange = 8D;
    @ConfigDoc(value = "Speed of a thrown arrow, in blocks per tick.", impact = "Higher values make the volley fly faster and hit harder.")
    double speed = 1.6D;
    @ConfigDoc(value = "Base damage of a thrown arrow.", impact = "Higher values make each arrow hurt more.")
    double damage = 2D;
  }
}
