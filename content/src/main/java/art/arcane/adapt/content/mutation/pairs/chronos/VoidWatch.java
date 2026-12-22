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
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Rift, third ability: fall below the floor of the world while sneaking with Pocket Watch and it
 * blinks you back to the last solid block you stood on.
 */
public final class VoidWatch extends PairAbility<VoidWatch.Config> {
  /** One cheap level: it only matters where the void is in reach, which is mostly the End. */
  static final MutationPrice PRICE = new MutationPrice(2, 2, 0D, 1);

  private static final Id PEARL = Id.minecraft("ender_pearl");
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id RESISTANCE = Id.minecraft("fire_resistance");
  private final Map<UUID, Foothold> lastGround = playerState();

  private record Foothold(Loc at, long seen) {
  }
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
    boolean below = at.y() < at.world().minHeight() - getConfig().depthBelowFloor;
    boolean lava = !below && (player.isInLava() || LAVA.equals(at.world().blockAt(at).type()));
    if (!below && !lava && player.isOnGround()) {
      remember(player, at);
      return;
    }
    if ((!below && !lava) || (lava && player.effect(RESISTANCE) != null) || !lastGround.containsKey(player.uuid())) {
      return;
    }
    ChronosPocketWatch watch = WatchKit.pocketWatch();
    boolean free = below && watching(player);
    if (watch != null && watch.getActiveLevel(player) > 0 && (free || player.inventory().contains(PEARL, 1))) {
      fire(player, null, at, false, new Rescue(free, lava));
    }
  }

  private record Rescue(boolean free, boolean lava) {
  }

  /** Pocket Watch's key held: sneak on Bukkit, its binding where the client reports one. */
  private static boolean watching(PlayerRef player) {
    return BindingRoute.keyed(player) ? BindingRoute.down(player, ChronosDeclarations.POCKET_WATCH)
        : player.isSneaking();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Rescue rescue = context(Rescue.class);
    Foothold back = lastGround.get(player.uuid());
    Loc from = player.location();
    if (back == null || rescue == null || !back.at().sameWorld(from)
        || AdaptApi.clock().millis() - back.seen() > getConfig().memoryMillis || !safe(back.at())) {
      return Outcome.MISSED;
    }
    Loc ground = RiftBlink.admitPredicted(this, player, from, back.at());
    if (ground == null || !safe(ground)) {
      return Outcome.MISSED;
    }
    if (!rescue.free() && !payItemCost(player, "pearl", AdaptApi.platform().host().items().create(PEARL, 1), 1,
        () -> player.inventory().removeItem(PEARL, 1) == 1)) {
      return Outcome.MISSED;
    }
    if (rescue.lava()) {
      player.setFireTicks(0);
    }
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
    Foothold known = lastGround.get(player.uuid());
    long now = AdaptApi.clock().millis();
    if (known != null && known.at().sameWorld(at) && known.at().blockX() == at.blockX()
        && known.at().blockY() == at.blockY() && known.at().blockZ() == at.blockZ() && now - known.seen() < 500L) {
      return;
    }
    Loc center = new Loc(at.world(), at.blockX() + 0.5D, at.blockY(), at.blockZ() + 0.5D, at.yaw(), at.pitch());
    if (safe(center)) {
      lastGround.put(player.uuid(), new Foothold(center, now));
    }
  }

  private static boolean safe(Loc at) {
    int cx = at.blockX() >> 4;
    int cz = at.blockZ() >> 4;
    if (!at.world().isChunkLoaded(cx, cz) || !AdaptApi.scheduler().owns(at.world(), cx, cz)) {
      return false;
    }
    BlockRef feet = at.world().blockAt(at);
    BlockRef head = feet.relative(0, 1, 0);
    BlockRef floor = feet.relative(0, -1, 0);
    return floor.isSolid() && !HAZARDS.contains(floor.type().path()) && feet.isPassable() && !feet.isLiquid()
        && head.isPassable() && !head.isLiquid() && !HAZARDS.contains(feet.type().path()) && !HAZARDS.contains(head.type().path());
  }

  private static final Set<String> HAZARDS = Set.of("cactus", "magma_block", "campfire", "soul_campfire",
      "fire", "soul_fire", "powder_snow", "sweet_berry_bush", "wither_rose", "pointed_dripstone");

  @ConfigDescription("Pocket Watch rescues you from lava or the void for a pearl. Sneak over the void to save the pearl.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks below the floor of the world you must fall before the blink.", impact = "Higher values let you fall further first.")
    double depthBelowFloor = 2D;
    @ConfigDoc(value = "How long solid ground stays available as a landing.", impact = "Longer windows cover longer falls.")
    long memoryMillis = 15_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L};
    }
  }
}
