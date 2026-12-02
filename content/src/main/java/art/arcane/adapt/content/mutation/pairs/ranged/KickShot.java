package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Agility, second ability: an arrow loosed while clinging to a wall, as Wall Jump latches, kicks you off
 * the wall away from your aim with Lunge Shot's recoil, a set number of times per airtime.
 */
public final class KickShot extends PairAbility<KickShot.Config> {
  /** Room over the kick for the run speed it starts from, so the server's speed check passes a real kick. */
  private static final double MAX_SPEED_SLACK = 1.0D;
  private static final List<BlockFace> SIDES = List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST);
  private final Map<UUID, Integer> kicks = playerState();
  /** Each player's last wall shot tick: a crossbow's multishot looses every arrow on one tick and kicks once. */
  private final Map<UUID, Long> kickTicks = playerState();
  /** Players whose client kernel may hold fewer kicks than an airtime allows; their next landing refills it. */
  private final Map<UUID, Boolean> refills = playerState();
  private Subscription kicked = Subscription.NONE;

  public KickShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
    MotionLedger.onReset(this, (KickShot self, PlayerRef player) -> RangedFidelity.resyncHands(player, () -> {
      if (self.getActiveLevel(player) > 0) {
        self.predict(player, self.getActiveLevel(player));
      }
    }));
  }

  @Override
  protected void onRuntimeActivated() {
    kicked = MotionLedger.port().onAct(RangedFidelity.KERNEL_KICK_SHOT,
        (PlayerRef player, MotionResult result) -> refills.put(player.uuid(), Boolean.TRUE));
  }

  @Override
  public void unregister() {
    kicked.cancel();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().kickByLevel, level), 1), 1);
    statLore(v, byLevel(getConfig().kicksPerAirtimeByLevel, level), 2);
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    predict(player, level);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    predict(e.player(), getActiveLevel(e.player()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    RangedFidelity.resyncHands(e.player(), () -> predict(e.player(), getActiveLevel(e.player())));
  }

  /**
   * Hands the kick to the player's client, which applies it on the release tick off the wall it touches while
   * sneaking, spending one of the airtime's kick charges.
   */
  private boolean predict(PlayerRef player, int level) {
    double speed = getConfig().lungePush * byLevel(getConfig().kickByLevel, Math.max(1, level));
    boolean predicted = RangedFidelity.syncKernel(player, RangedFidelity.KERNEL_KICK_SHOT, level, Map.of(
        "speed", speed,
        "lift", getConfig().lift,
        "maxSpeed", speed + getConfig().lift + MAX_SPEED_SLACK));
    if (predicted) {
      refills.put(player.uuid(), Boolean.TRUE);
    }
    return predicted;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityShootBowEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().launchers, getConfig().projectiles);
    if (player == null || player.isOnGround() || !player.isSneaking() || getActiveLevel(player) <= 0 || !againstWall(player)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Long last = kickTicks.put(player.uuid(), now);
    if (last != null && last == now) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if ((kicks.isEmpty() && refills.isEmpty()) || !e.player().isOnGround()) {
      return;
    }
    PlayerRef player = e.player();
    kicks.remove(player.uuid());
    if (refills.remove(player.uuid()) != null) {
      int level = getActiveLevel(player);
      MotionLedger.port().charge(player, RangedFidelity.KERNEL_KICK_SHOT,
          level <= 0 ? 0 : byLevel(getConfig().kicksPerAirtimeByLevel, level), 0);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityShootBowEvent shot = context(EntityShootBowEvent.class);
    PlayerRef player = use.player();
    int used = kicks.getOrDefault(player.uuid(), 0);
    if (shot == null || used >= byLevel(getConfig().kicksPerAirtimeByLevel, use.level())) {
      return Outcome.MISSED;
    }
    Vec3 aim = ArrowShots.arrow(shot).velocity();
    if (aim.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    kicks.put(player.uuid(), used + 1);
    if (predict(player, use.level())) {
      player.setFallDistance(0F);
      return Outcome.INSTANT;
    }
    Vec3 push = aim.normalize().multiply(-getConfig().lungePush * byLevel(getConfig().kickByLevel, use.level()));
    player.setVelocity(push.withY(Math.max(push.y(), getConfig().lift)));
    player.setFallDistance(0F);
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player).burst(Particles.CLOUD, 8, 0.3D);
    return Outcome.INSTANT;
  }

  private static boolean againstWall(PlayerRef player) {
    Loc at = player.location();
    BlockRef feet = at.world().blockAt(at);
    for (BlockFace side : SIDES) {
      BlockRef wall = feet.relative(side);
      double gap = side.dx() != 0 ? Math.abs((wall.x() + (side.dx() < 0 ? 1D : 0D)) - at.x()) : Math.abs((wall.z() + (side.dz() < 0 ? 1D : 0D)) - at.z());
      if ((wall.isSolid() || wall.relative(BlockFace.UP).isSolid()) && gap <= 0.5D) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("An arrow loosed while clinging to a wall kicks you off it, away from your aim.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "How many times Lunge Shot's push the kick gives at levels 1, 2 and 3.", impact = "Higher values kick you farther.")
    double[] kickByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Kicks allowed per airtime at levels 1, 2 and 3.", impact = "Higher values chain more kicks before landing.")
    int[] kicksPerAirtimeByLevel = {1, 2, 2};
    @ConfigDoc(value = "Lunge Shot's push the kick is measured against, in blocks per tick.", impact = "Higher values kick harder at every level.")
    double lungePush = 0.9D;
    @ConfigDoc(value = "Least upward speed of a kick, in blocks per tick.", impact = "Higher values lift you more off the wall.")
    double lift = 0.25D;
  }
}
