package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.kinetics.KineticsLungeConductor;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityLungeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;

/** Hunter leading Kinetics, third ability: a spear lunge at a mob on your blood trail homes onto it. */
public final class TrailLunge extends PairAbility<TrailLunge.Config> {
  public TrailLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_rod"));
    requires(KineticsLungeConductor.ID, StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityLungeEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0
        || HunterKit.level(player, KineticsLungeConductor.ID) <= 0) {
      return;
    }
    EntityRef prey = HunterKit.nearestTrailed(player);
    if (prey instanceof LivingRef quarry) {
      fire(player, quarry, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef prey = use.target();
    PlayerRef player = use.player();
    if (prey == null || !prey.location().sameWorld(player.location())) {
      return Outcome.MISSED;
    }
    double reach = byLevel(getConfig().reachByLevel, use.level());
    Vec3 to = prey.location().add(0D, prey.height() * 0.5D, 0D).position().subtract(player.location().position());
    double distance = to.length();
    Vec3 look = player.eyeLocation().direction().normalize();
    if (distance < 1.0E-3D || distance > reach || look.dot(to.multiply(1D / distance)) < getConfig().minAim) {
      return Outcome.MISSED;
    }
    double speed = Math.min(getConfig().maxSpeed, getConfig().speedPerBlock * distance);
    Vec3 aim = prey.location().add(0D, prey.height() * 0.5D, 0D).position();
    if (!HunterFidelity.arm(player, HunterFidelity.KERNEL_TRAIL_LUNGE, use.level(), Map.of("speed", speed,
        "lift", getConfig().lift, "target", 1D, "tx", aim.x(), "ty", aim.y(), "tz", aim.z()))) {
      player.setVelocity(to.multiply(speed / distance).add(0D, getConfig().lift, 0D));
    }
    cue(player, new FxCue(HunterFidelity.CUE_TRAIL_LUNGE, FxArgs.builder().vector("direction", to).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.CRIT, 6, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A spear lunge at a mob on your blood trail homes onto it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest trailed mob the lunge homes onto at levels 1, 2 and 3, in blocks.", impact = "Higher values steer onto prey farther away.")
    double[] reachByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "How closely you must face the prey, as the cosine of the angle off your aim.", impact = "Higher values need a straighter aim.")
    double minAim = 0.5D;
    @ConfigDoc(value = "Lunge speed per block of distance to the prey.", impact = "Higher values cover the gap faster.")
    double speedPerBlock = 0.22D;
    @ConfigDoc(value = "Fastest the homing lunge may launch you.", impact = "Higher values allow longer homing dashes.")
    double maxSpeed = 2.2D;
    @ConfigDoc(value = "Upward lift added to the lunge.", impact = "Higher values arc the lunge over obstacles.")
    double lift = 0.15D;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
