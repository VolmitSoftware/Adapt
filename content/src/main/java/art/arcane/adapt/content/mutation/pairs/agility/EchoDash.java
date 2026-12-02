package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.fx.MotionRigs;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.content.adaptation.agility.motion.MotionPush;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityDash;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Chronos, second ability: an Air Dash plays itself again a moment later as a Temporal Echo, a second,
 * shorter push along wherever you aim then, once per airtime.
 */
public final class EchoDash extends PairAbility<EchoDash.Config> {
  private static final Id CUE = Id.adapt("agility/echo_dash");
  private final AgilityMoves.DashSpotter dashes = new AgilityMoves.DashSpotter(this, this::watchesDash, this::onDash);
  private final Map<UUID, Boolean> echoed = playerState();

  public EchoDash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("echo_shard"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().echoShareByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().delayTicksByLevel, level) * 50D, 1), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerInteractEvent e) {
    dashes.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerInteractEvent e) {
    dashes.after(e);
  }

  private boolean watchesDash(PlayerRef player) {
    return getActiveLevel(player) > 0 && !echoed.containsKey(player.uuid());
  }

  private void onDash(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!echoed.isEmpty() && e.player().isOnGround()) {
      echoed.remove(e.player().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Vec3 thrown = player.velocity().withY(0D);
    double speed = thrown.length() * byLevel(getConfig().echoShareByLevel, use.level());
    if (speed <= 1.0E-3D) {
      return Outcome.MISSED;
    }
    echoed.put(player.uuid(), true);
    long delay = Math.max(1L, byLevel(getConfig().delayTicksByLevel, use.level()));
    Loc start = player.location();
    AdaptApi.scheduler().runEntity(player, () -> echo(player, speed, start), delay);
    return Outcome.lasting(player, (int) delay);
  }

  private void echo(PlayerRef player, double speed, Loc start) {
    if (!player.isOnline() || !AgilityDash.eligible(player)) {
      return;
    }
    Vec3 direction = AgilityDash.direction(player);
    if (direction == null) {
      return;
    }
    MotionPush.velocity(player, new Vec3(direction.x() * speed, Math.max(player.velocity().y(), 0D) + getConfig().echoLift,
        direction.z() * speed));
    player.setFallDistance(0F);
    Vec3 path = player.location().position().subtract(start.position());
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).number("dx", -path.x()).number("dy", -path.y()).number("dz", -path.z())
        .vector("aim", direction).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      MotionRigs.afterimage(this, start, start.yaw(), path, Rgb.of(0xC4B0FF), 10, FxKind.AESTHETIC, player);
      fx.sound(Sounds.ENTITY_PHANTOM_FLAP, 0.5F, 0.8F);
    });
  }

  @ConfigDescription("An Air Dash repeats itself a moment later along your aim, once per airtime.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Echo push as a share of the dash at levels 1, 2 and 3.", impact = "Higher values carry the echo further.")
    double[] echoShareByLevel = {0.4D, 0.55D, 0.7D};
    @ConfigDoc(value = "Ticks between the dash and its echo at levels 1, 2 and 3.", impact = "Lower values make the echo follow sooner.")
    long[] delayTicksByLevel = {12L, 10L, 8L};
    @ConfigDoc(value = "Upward push the echo adds, in blocks per tick.", impact = "Higher values keep the echo airborne longer.")
    double echoLift = 0.08D;
  }
}
