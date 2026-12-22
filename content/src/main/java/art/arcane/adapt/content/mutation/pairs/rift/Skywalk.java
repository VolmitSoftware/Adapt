package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkKernel;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;

/**
 * Rift leading Agility, third ability: in mid-air Phase Step recharges at once after each blink, a few times before
 * you must land, and every blink refills your Skyrunner air charges.
 */
public final class Skywalk extends PairAbility<Skywalk.Config> {
  private static final Id CUE = Id.adapt("rift/skywalk");
  private static final long TICK_MILLIS = 50L;

  private final Map<UUID, Integer> blinks = playerState();
  private Subscription recharges = Subscription.NONE;

  public Skywalk(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("amethyst_shard"));
    requires(PhaseStep.ID, Skyrunner.ID);
    recharges = PhaseStep.cooldownOverride(this::recharge);
  }

  @Override
  public void unregister() {
    recharges.cancel();
    recharges = Subscription.NONE;
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().chainBlinksByLevel, level), 0), 1);
  }

  /** The recharge Phase Step uses for {@code player} now: the short gap while the airtime still has chain blinks. */
  private long recharge(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !airborne(player) || chainLeft(player, level) <= 0) {
      return 0L;
    }
    return Math.max(1L, getConfig().minGapMillis);
  }

  private int chainLeft(PlayerRef player, int level) {
    int taken = blinks.getOrDefault(player.uuid(), 0);
    return byLevel(getConfig().chainBlinksByLevel, level) - Math.max(0, taken - 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!airborne(e.player())) {
      blinks.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !RiftMoves.isPhase(e) || !airborne(player)) {
      return;
    }
    blinks.merge(player.uuid(), 1, Integer::sum);
    fire(player, null, e.to(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    blinks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerTeleportEvent e = context(PlayerTeleportEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int step = blinks.getOrDefault(player.uuid(), 1);
    if (chainLeft(player, use.level()) > 0) {
      readyPredictedBlink(player);
    }
    AdaptApi.scheduler().runEntity(player, () -> refill(player), 1L);
    Loc from = RiftMoves.from(e);
    Loc to = e.to();
    Vec3 back = from.sameWorld(to) ? from.position().subtract(to.position()) : Vec3.ZERO;
    FxArgs args = FxArgs.builder().number("dx", back.x()).number("dy", back.y()).number("dz", back.z())
        .integer("step", step).build();
    cue(to, new FxCue(CUE, args), FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx
        .ring(Particles.REVERSE_PORTAL, 1D, 14, 0.9D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.5F, 1F + 0.15F * Math.min(step, 5)));
    return Outcome.QUIET;
  }

  /** Clears the client's blink cooldown down to the gap, so the next double jump can blink as soon as the gap ends. */
  private void readyPredictedBlink(PlayerRef player) {
    MotionPort port = MotionLedger.port();
    if (!port.available()) {
      return;
    }
    MotionState state = port.state(player, RiftBlinkKernel.ID);
    port.charge(player, RiftBlinkKernel.ID, state.charges(), (int) Math.max(1L, getConfig().minGapMillis / TICK_MILLIS));
  }

  private static void refill(PlayerRef player) {
    if (!player.isOnline() || player.isDead() || !airborne(player)) {
      return;
    }
    Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
    int level = skyrunner == null || !skyrunner.isEnabled() ? 0 : skyrunner.getActiveLevel(player);
    if (level > 0) {
      int full = skyrunner.getMidAirCharges(level);
      skyrunner.setCharges(player, full, full);
    }
  }

  /** In the air and free: not on the ground, in water, riding or gliding, as the server sees it. */
  private static boolean airborne(PlayerRef player) {
    return !player.isOnGround() && !player.isInWater() && player.vehicle() == null && !player.isGliding();
  }

  @ConfigDescription("In mid-air, Phase Step recharges at once after each blink for a few blinks, and every blink refills your Skyrunner air charges.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blinks after the first of an airtime that skip Phase Step's recharge, at levels 1, 2 and 3.", impact = "Higher values chain more blinks before you must land.")
    int[] chainBlinksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Least time between chained blinks, in milliseconds.", impact = "Higher values slow the chain.")
    long minGapMillis = 400L;
  }
}
