package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.agility.AgilityMoves;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Chronos leading Agility, first ability: every Skyrunner mid-air charge spent on an air dash or mid-air jump comes back
 * a second later, a few times per airtime, and the dashes reach farther. A mutated Agility dashes with Skyrunner, which
 * fuses Air Dash.
 */
public final class BorrowedAirtime extends PairAbility<BorrowedAirtime.Config> {
  static final Id CUE = Id.adapt("chronos/borrowed_airtime");
  private static final Id RETURNS = Id.adapt("chronos/borrowed_airtime/returns");

  private final AtomicLong airtimeIds = new AtomicLong();
  private final Map<UUID, Long> airtimes = new ConcurrentHashMap<>();
  private Subscription skyMoves = Subscription.NONE;

  public BorrowedAirtime(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  protected void onRuntimeActivated() {
    skyMoves = Skyrunner.onMove((PlayerRef player, Skyrunner.Move move) -> {
      if (move == Skyrunner.Move.AIR_JUMP || move == Skyrunner.Move.DASH) {
        if (move == Skyrunner.Move.DASH) {
          farther(player);
        }
        spent(player);
      }
    });
  }

  @Override
  public void unregister() {
    skyMoves.cancel();
    airtimes.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().returnsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().fartherByLevel, level), 0), 2);
  }

  /** A charge spent in the air: books one return for this airtime while under the cap and winds it back later. */
  private void spent(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !airborne(player)
        || !AgilityMoves.Airtime.take(player, RETURNS, byLevel(getConfig().returnsByLevel, level))) {
      return;
    }
    long airtime = airtimes.computeIfAbsent(player.uuid(), (UUID ignored) -> airtimeIds.incrementAndGet());
    AdaptApi.scheduler().runEntity(player, () -> {
      Long current = airtimes.get(player.uuid());
      if (current != null && current == airtime && airborne(player)) {
        fire(player, null, player.location(), false);
      }
    }, Math.max(1L, getConfig().refundDelayTicks), () -> airtimes.remove(player.uuid()));
  }

  /**
   * Skyrunner's dash has no speed contribution of its own, so on the server path its throw is lengthened here; the
   * kernel path predicts Skyrunner's dash on the client and keeps its own length.
   */
  private void farther(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || MotionGrant.live() || !airborne(player)) {
      return;
    }
    double farther = 1D + byLevel(getConfig().fartherByLevel, level);
    Vec3 velocity = player.velocity();
    player.setVelocity(new Vec3(velocity.x() * farther, velocity.y(), velocity.z() * farther));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!AgilityMoves.refundAirCharges(player, 1)) {
      return Outcome.MISSED;
    }
    Vec3 feet = new Vec3(0D, 0.1D, 0D);
    cue(player, FxCue.of(CUE), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player, (FxEmitter cueFx) -> cueFx
        .particle(Particles.CLOUD, 4, feet.x(), feet.y(), feet.z(), 0.15D, 0.02D)
        .particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 2, feet.x(), feet.y() + 0.1D, feet.z(), 0.1D, 0D)
        .sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.35F, 1.2F)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.4F, 1.4F));
    ChronosCues.packCard(this, player.location().add(feet), player, PackLook.STAR, SkillMaterial.CHRONOS_BRASS, 0.25D,
        Quat.IDENTITY, 6);
    return Outcome.QUIET;
  }

  /** In the air on their own: not standing, riding, swimming, gliding or flying, and in survival or adventure. */
  static boolean airborne(PlayerRef player) {
    GameMode mode = player.gameMode();
    return !player.isOnGround() && (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE) && !player.isFlying()
        && !player.isGliding() && !player.isSwimming() && player.vehicle() == null;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (!airtimes.isEmpty() && (e.player().isOnGround() || e.player().isInWater())) {
      airtimes.remove(e.player().uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerTeleportEvent e) {
    airtimes.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerChangedWorldEvent e) {
    airtimes.remove(e.player().uuid());
  }

  @Handle
  public void on(PlayerDeathEvent e) {
    airtimes.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    airtimes.remove(e.player().uuid());
  }

  @ConfigDescription("Skyrunner mid-air charges spent on air dashes and mid-air jumps come back a moment later, and the dashes reach farther.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Spent charges returned per airtime at levels 1, 2 and 3.", impact = "Higher values allow more dashes and air jumps before landing.")
    int[] returnsByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks after a charge is spent before it comes back.", impact = "Lower values chain dashes faster.")
    long refundDelayTicks = 20L;
    @ConfigDoc(value = "Extra air dash distance at levels 1, 2 and 3.", impact = "Higher values throw each dash farther.")
    double[] fartherByLevel = {0.25D, 0.4D, 0.6D};
  }
}
