package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationPrice;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosPocketWatch;
import art.arcane.adapt.content.adaptation.chronos.ChronosRewind;
import art.arcane.adapt.content.adaptation.chronos.ChronosServerSnap;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ChronosDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Rift, third ability: fall below the floor of the world while sneaking with Pocket Watch and it
 * blinks you back to the last solid block you stood on.
 */
public final class VoidWatch extends PairAbility<VoidWatch.Config> {
  /** One cheap level: it only matters where the void is in reach, which is mostly the End. */
  static final MutationPrice PRICE = new MutationPrice(2, 2, 0D, 1);

  private final Map<UUID, Loc> lastGround = new ConcurrentHashMap<>();
  private final Map<UUID, Loc> snapping = new ConcurrentHashMap<>();
  private final ChronosServerSnap snap = new ChronosServerSnap(this::snapped);

  public VoidWatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("end_stone"));
    requires(ChronosPocketWatch.ID);
  }

  @Override
  public MutationPrice price() {
    return PRICE;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(cooldownMillis(level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    Loc at = player.location();
    if (player.isOnGround()) {
      remember(player, at);
      return;
    }
    ChronosPocketWatch watch = WatchKit.pocketWatch();
    if (at.y() < at.world().minHeight() - getConfig().depthBelowFloor && watching(player) && watch != null
        && watch.getActiveLevel(player) > 0 && lastGround.containsKey(player.uuid())) {
      fire(player, null, at, false);
    }
  }

  /** Pocket Watch's key held: sneak on Bukkit, its binding where the client reports one. */
  private static boolean watching(PlayerRef player) {
    return BindingRoute.keyed(player) ? BindingRoute.down(player, ChronosDeclarations.POCKET_WATCH)
        : player.isSneaking();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc ground = lastGround.get(player.uuid());
    if (ground == null || !ground.sameWorld(player.location()) || !checkRegion(player, ground)) {
      return Outcome.MISSED;
    }
    Loc from = player.location();
    player.setVelocity(new Vec3(0D, 0D, 0D));
    player.setFallDistance(0F);
    snapping.put(player.uuid(), from);
    if (snap.snap(player, ground)) {
      return Outcome.INSTANT;
    }
    snapping.remove(player.uuid());
    player.teleport(ground, TeleportCause.PLUGIN).whenComplete((Boolean landed, Throwable failure) ->
        AdaptApi.scheduler().runEntity(player, () -> {
          if (failure == null && Boolean.TRUE.equals(landed) && player.isOnline()) {
            player.setFallDistance(0F);
            ChronosRewind.departFx(this, player, from, ground);
            ChronosRewind.arriveFx(this, player);
          }
        }));
    return Outcome.INSTANT;
  }

  /** The client already snapped back to the ground: the server confirms the spot in place and plays the arrival. */
  private void snapped(PlayerRef player, MotionResult result) {
    Loc from = snapping.remove(player.uuid());
    if (from == null) {
      return;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (!player.isOnline() || player.isDead()) {
        return;
      }
      Loc ground = player.location();
      player.setFallDistance(0F);
      player.teleport(ground, TeleportCause.PLUGIN);
      ChronosRewind.departFx(this, player, from, ground);
      ChronosRewind.arriveFx(this, player);
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastGround.remove(e.player().uuid());
    snapping.remove(e.player().uuid());
    snap.forget(e.player().uuid());
  }

  private void remember(PlayerRef player, Loc at) {
    Loc known = lastGround.get(player.uuid());
    if (known != null && known.sameWorld(at) && known.blockX() == at.blockX() && known.blockY() == at.blockY()
        && known.blockZ() == at.blockZ()) {
      return;
    }
    BlockRef below = at.world().blockAt(at.blockX(), at.blockY() - 1, at.blockZ());
    if (below.isSolid()) {
      lastGround.put(player.uuid(), new Loc(at.world(), at.blockX() + 0.5D, at.blockY(), at.blockZ() + 0.5D));
    }
  }

  @ConfigDescription("Falling into the void while sneaking with Pocket Watch blinks you back to your last solid ground.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks below the floor of the world you must fall before the blink.", impact = "Higher values let you fall further first.")
    double depthBelowFloor = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L};
    }
  }
}
