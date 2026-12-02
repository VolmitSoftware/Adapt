package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.fx.GearRigs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Axes leading Agility, first ability: a Ground Smash takes in the speed you brought to it. Out of a sprint or a high
 * jump it hits harder and throws mobs forward along your run.
 */
public final class MomentumSmash extends PairAbility<MomentumSmash.Config> {
  private final SmashLanding landing = new SmashLanding(this);

  public MomentumSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  protected void onRuntimeActivated() {
    landing.listen();
  }

  @Override
  public void unregister() {
    landing.close();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().throwBlocksByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerToggleSneakEvent e) {
    landing.sneak(e, getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    double fall = player.fallDistance();
    Vec3 run = e.to() == null ? new Vec3(0D, 0D, 0D) : e.to().position().subtract(e.from().position());
    SmashLanding.Smash smash = landing.lands(e, getActiveLevel(player));
    if (smash == null) {
      return;
    }
    double horizontal = Math.sqrt(run.x() * run.x() + run.z() * run.z());
    double momentum = Math.min(1D, Math.max(player.isSprinting() ? horizontal / getConfig().fullSpeed : 0D,
        fall / getConfig().fullFall));
    if (momentum <= 0D || !fire(player, null, player.location(), false, new Landed(smash, momentum, run))) {
      landing.smash(player, player.location(), smash);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    landing.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Landed landed = context(Landed.class);
    if (landed == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc center = use.center();
    double bonus = byLevel(getConfig().bonusByLevel, use.level()) * landed.momentum();
    Vec3 forward = forward(player, landed.run());
    landing.smash(player, center, landed.smash().scaled(1D + bonus),
        (ShockSpec ring) -> ring.cone(forward, Math.max(90D, 300D - 160D * Math.min(1D, landed.momentum()))));
    double speed = byLevel(getConfig().throwBlocksByLevel, use.level()) * getConfig().velocityPerBlock * landed.momentum();
    for (LivingRef target : AxesKit.around(player, center, landed.smash().radius())) {
      if (canDamageTarget(player, target)) {
        target.setVelocity(forward.multiply(speed).add(0D, getConfig().lift, 0D));
      }
    }
    if (!ShockPort.current().available()) {
      GearRigs.slash(this, center.add(0D, 0.3D, 0D), Vec3.UP, forward, landed.smash().radius(), 70D, 20D, GearRigs.ground(center, GearRigs.DUST), 8,
          FxKind.AESTHETIC, player, GearRigs.EVERYONE);
    }
    return Outcome.INSTANT;
  }

  private static Vec3 forward(PlayerRef player, Vec3 run) {
    Vec3 flat = new Vec3(run.x(), 0D, run.z());
    if (flat.lengthSquared() < 1.0E-6D) {
      Vec3 look = player.eyeLocation().direction();
      flat = new Vec3(look.x(), 0D, look.z());
    }
    return flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize();
  }

  private record Landed(SmashLanding.Smash smash, double momentum, Vec3 run) {
  }

  @ConfigDescription("A Ground Smash out of a sprint or a high jump hits harder and throws mobs forward along your run.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra smash damage at full momentum, at levels 1, 2 and 3.", impact = "Higher values reward fast landings more.")
    double[] bonusByLevel = {0.2D, 0.4D, 0.6D};
    @ConfigDoc(value = "Blocks launched mobs are thrown forward at full momentum, at levels 1, 2 and 3.", impact = "Higher values throw mobs farther.")
    double[] throwBlocksByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Sprinting speed in blocks per tick that counts as full momentum.", impact = "Lower values reach full momentum sooner.")
    double fullSpeed = 0.28D;
    @ConfigDoc(value = "Blocks fallen that count as full momentum, as from a Super Jump.", impact = "Lower values reach full momentum from shorter jumps.")
    double fullFall = 6D;
    @ConfigDoc(value = "Launch speed per block of throw, in blocks per tick.", impact = "Raise it if mobs land short.")
    double velocityPerBlock = 0.12D;
    @ConfigDoc(value = "Upward speed given to thrown mobs.", impact = "Higher values throw them higher.")
    double lift = 0.35D;
  }
}
