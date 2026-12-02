package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallLatch;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Agility, first ability: clinging to a wall while sneaking veils you, so only a mob watching from close
 * range sees you, and letting go leaves a Shadow Decoy clinging to the wall. The latch is read from where you
 * are (sneaking, off the ground, beside a solid block), as Wall Jump and Skyrunner latch.
 */
public final class ClingingShadow extends PairAbility<ClingingShadow.Config> {
  private final Map<UUID, BlockRef> walls = new ConcurrentHashMap<>();
  private final AgilityWallLatch latch = new AgilityWallLatch(this, walls);
  private final Set<UUID> latched = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> nextCheck = new ConcurrentHashMap<>();
  private final Cover cover = new Cover();

  public ClingingShadow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("vine"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().hiddenBeyondByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    boolean was = latched.contains(player.uuid());
    if (!was && (!player.isSneaking() || player.isOnGround())) {
      return;
    }
    int level = getActiveLevel(player);
    boolean now = level > 0 && player.isSneaking() && !player.isOnGround() && latch.findWall(player) != null;
    if (now) {
      latched.add(player.uuid());
      long at = System.currentTimeMillis();
      Long next = nextCheck.get(player.uuid());
      if (next == null || at >= next) {
        nextCheck.put(player.uuid(), at + getConfig().checkMillis);
        if (Cover.watched(player, 0D, byLevel(getConfig().hiddenBeyondByLevel, level))) {
          cover.release(player);
        } else {
          cover.hold(player);
        }
      }
      return;
    }
    if (was) {
      letGo(player, level);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef player = e.player();
    if (!e.isSneaking() && latched.contains(player.uuid())) {
      letGo(player, getActiveLevel(player));
    }
  }

  private void letGo(PlayerRef player, int level) {
    latched.remove(player.uuid());
    nextCheck.remove(player.uuid());
    cover.release(player);
    if (level > 0) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    latched.remove(e.player().uuid());
    nextCheck.remove(e.player().uuid());
    cover.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    StealthShadowDecoy decoys = StealthKit.decoys();
    PlayerRef player = use.player();
    BlockRef wall = latch.findWall(player);
    if (decoys == null || wall == null) {
      return Outcome.MISSED;
    }
    Vec3 normal = wallNormal(player, wall);
    EntityRef decoy = decoys.spawnDecoy(this, player, getConfig().decoyTicks, getConfig().decoyAggroRadius,
        (PlayerRef owner) -> {
        }, (DecoySpec.Builder spec) -> spec.clinging(normal));
    if (decoy == null) {
      return Outcome.MISSED;
    }
    decoy.setGravity(false);
    cue(player.location().add(0, 1, 0), FxCue.of(StealthDeclarations.cue("veil_enter")), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.SQUID_INK, 8, 0.3D));
    return Outcome.lasting(decoy, getConfig().decoyTicks);
  }

  /** The level unit vector from the face of {@code wall} out toward {@code player}, along its strongest axis. */
  static Vec3 wallNormal(PlayerRef player, BlockRef wall) {
    double dx = player.location().x() - (wall.x() + 0.5D);
    double dz = player.location().z() - (wall.z() + 0.5D);
    if (Math.abs(dx) >= Math.abs(dz)) {
      return new Vec3(Math.signum(dx) == 0.0D ? 1.0D : Math.signum(dx), 0.0D, 0.0D);
    }
    return new Vec3(0.0D, 0.0D, Math.signum(dz));
  }

  @Override
  public void unregister() {
    latched.clear();
    walls.clear();
    nextCheck.clear();
    cover.clear();
    super.unregister();
  }

  @ConfigDescription("Clinging to a wall hides you from mobs past close range; letting go leaves a decoy on the wall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Only a mob watching from within this many blocks sees you while you cling, at levels 1, 2 and 3.", impact = "Lower values hide you from closer mobs.")
    double[] hiddenBeyondByLevel = {6D, 4D, 2D};
    @ConfigDoc(value = "How long the clinging decoy stands, in ticks.", impact = "Higher values keep hunters busy longer.")
    int decoyTicks = 80;
    @ConfigDoc(value = "Reach in blocks the clinging decoy pulls mobs from.", impact = "Higher values distract mobs from farther away.")
    double decoyAggroRadius = 12D;
    @ConfigDoc(value = "Time between two checks for close watchers while you cling, in milliseconds.", impact = "Lower values react faster but scan more.")
    long checkMillis = 250L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
