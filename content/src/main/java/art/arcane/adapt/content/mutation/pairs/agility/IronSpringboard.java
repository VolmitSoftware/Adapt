package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mob.AccentPort;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityHighJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

/**
 * Agility leading Golemancy, first ability: sprinting into one of your golems vaults you off its shoulders, up and
 * forward, and a wall jump made beside one of your golems launches harder as it braces you.
 */
public final class IronSpringboard extends PairAbility<IronSpringboard.Config> {
  private static final Id CUE = Id.adapt("agility/iron_springboard");
  private final AgilityMoves.ReleaseSpotter releases = new AgilityMoves.ReleaseSpotter(
      this, this::watchesWallKick, this::onWallKick);

  public IronSpringboard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().upBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().forwardBlocksByLevel, level), 0), 2);
    statLore(v, Format.f(byLevel(getConfig().releaseByLevel, level), 1) + "x", 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || player.vehicle() != null || !player.isOnGround() || getActiveLevel(player) <= 0) {
      return;
    }
    MobRef golem = OwnedGolems.nearest(player, getConfig().touchBlocks, null);
    if (golem != null && ahead(player, golem)) {
      fire(player, golem, golem.location(), false);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    releases.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    releases.after(e);
  }

  private boolean watchesWallKick(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onWallKick(PlayerRef player) {
    if (OwnedGolems.nearest(player, getConfig().braceBlocks, null) != null) {
      Vec3 launch = player.velocity();
      MotionPush.velocity(player, launch.withY(launch.y() * byLevel(getConfig().releaseByLevel, getActiveLevel(player))));
      cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_IRON_GOLEM_STEP, 0.7F, 1.2F));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 look = player.location().direction().withY(0D);
    if (look.lengthSquared() <= 1.0E-4D) {
      return Outcome.MISSED;
    }
    look = look.normalize();
    double up = AgilityHighJump.launchVelocity(byLevel(getConfig().upBlocksByLevel, use.level()));
    double forward = byLevel(getConfig().forwardBlocksByLevel, use.level()) * getConfig().forwardSpeedPerBlock;
    MotionPush.velocity(player, new Vec3(look.x() * forward, up, look.z() * forward));
    player.setFallDistance(0F);
    EntityRef golem = use.target();
    FxArgs.Builder args = FxArgs.builder().id("ability", getId()).number("up", up).flag("throw", true);
    if (golem != null) {
      args.entity("golem", golem.uuid());
      AccentPort.current().play(golem, AccentPort.Accent.OFFER);
    }
    cue(player, new FxCue(CUE, args.build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CLOUD, 6, 0.3D)
        .sound(Sounds.ENTITY_IRON_GOLEM_ATTACK, 0.6F, 1.4F));
    return Outcome.INSTANT;
  }

  private static boolean ahead(PlayerRef player, MobRef golem) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 toward = golem.location().position().subtract(player.location().position()).withY(0D);
    return look.lengthSquared() > 1.0E-4D && toward.lengthSquared() > 1.0E-4D
        && look.normalize().dot(toward.normalize()) >= 0.5D;
  }

  @ConfigDescription("Sprinting into your golem vaults you off it, and wall jumps beside your golem launch harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Height of the vault at levels 1, 2 and 3, in blocks.", impact = "Higher values vault higher.")
    double[] upBlocksByLevel = {2D, 3D, 3D};
    @ConfigDoc(value = "Reach of the vault at levels 1, 2 and 3, in blocks.", impact = "Higher values vault farther.")
    double[] forwardBlocksByLevel = {4D, 5D, 6D};
    @ConfigDoc(value = "Wall jump launch beside a golem against a plain one at levels 1, 2 and 3.", impact = "Higher values launch harder.")
    double[] releaseByLevel = {1.3D, 1.6D, 2D};
    @ConfigDoc(value = "Forward speed per block of reach, in blocks per tick.", impact = "Higher values throw the vault farther.")
    double forwardSpeedPerBlock = 0.1D;
    @ConfigDoc(value = "How close the golem must be to vault off, in blocks.", impact = "Higher values vault from farther away.")
    double touchBlocks = 1.6D;
    @ConfigDoc(value = "How close a golem must be to brace a wall jump, in blocks.", impact = "Higher values brace from farther away.")
    double braceBlocks = 2.5D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
