package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.field.Field;
import art.arcane.adapt.api.field.FieldPort;
import art.arcane.adapt.api.field.FieldSpec;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.KeenEyeScan;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.chronos.RecallKit;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovery leading Chronos, third ability: a clock click at a spawner you can see stops it spawning for a while, as
 * Stasis Field holds time still.
 */
public final class StalledSpawner extends PairAbility<StalledSpawner.Config> {
  private static final double LOOK_REACH = 16D;

  private final Map<Stall, Long> stalled = new ConcurrentHashMap<>();
  private final Map<Stall, Field> fields = new ConcurrentHashMap<>();

  public StalledSpawner(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spawner"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(stallMillis(level), 0), 1);
  }

  /**
   * A plain clock click at a spawner; a sneaking clock click on a block stays Time Lord's restore. A click at a spawner
   * is always this ability's, so it is denied even while the stall is cooling down.
   */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !e.action().isRightClick() || RecallKit.clickTaken(e) || player.isSneaking()
        || !FirstSightMark.CLOCK.equals(player.inventory().mainHand().type())) {
      return;
    }
    BlockRef spawner = getActiveLevel(player) > 0 ? lookedSpawner(player) : null;
    if (spawner != null) {
      fire(player, null, spawner.location(), false, e);
      e.setCancelled(true);
    }
  }

  /** The spawner the player looks at within reach, or null. */
  static @Nullable BlockRef lookedSpawner(PlayerRef player) {
    BlockRef looked = player.targetBlock(LOOK_REACH);
    return looked != null && KeenEyeScan.isSpawner(looked.type()) ? looked : null;
  }

  @Handle(priority = EventPriority.HIGHEST, ignoreCancelled = true)
  public void on(CreatureSpawnEvent e) {
    if (stalled.isEmpty() || (e.reason() != CreatureSpawnEvent.Reason.SPAWNER && e.reason() != CreatureSpawnEvent.Reason.TRIAL_SPAWNER)) {
      return;
    }
    long now = System.currentTimeMillis();
    stalled.values().removeIf((Long until) -> until < now);
    Loc at = e.location();
    for (Stall stall : stalled.keySet()) {
      if (stall.near(at, getConfig().spawnRadius)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(BlockBreakEvent e) {
    if (stalled.isEmpty() && fields.isEmpty()) {
      return;
    }
    Loc at = e.block().location();
    Stall stall = new Stall(at.world().uid(), at.blockX(), at.blockY(), at.blockZ());
    stalled.remove(stall);
    Field field = fields.remove(stall);
    if (field != null) {
      field.close();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerInteractEvent e = context(PlayerInteractEvent.class);
    Loc at = use.at();
    if (e == null || at == null) {
      return Outcome.MISSED;
    }
    Stall stall = new Stall(at.world().uid(), at.blockX(), at.blockY(), at.blockZ());
    stalled.put(stall, System.currentTimeMillis() + stallMillis(use.level()));
    int ticks = (int) (stallMillis(use.level()) / 50L);
    if (FieldPort.current().available()) {
      Optional<Field> field = FieldPort.current().open(at.add(0.5D, 0.5D, 0.5D), FieldSpec.builder(AdaptIds.EntityStyles.TIME_FIELD, 0.8D)
          .lifetimeTicks(ticks).owner(use.player()).args(FxArgs.builder().number("factor", 0D).integer("ticks", ticks).build()).build());
      Field previous = field.isPresent() ? fields.put(stall, field.get()) : fields.remove(stall);
      if (previous != null) {
        previous.close();
      }
    } else {
      fx(at.add(0.5D, 0.5D, 0.5D), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player()).burst(Particles.END_ROD, 12, 0.6D);
    }
    return Outcome.INSTANT;
  }

  @Override
  public void unregister() {
    stalled.clear();
    fields.values().forEach(Field::close);
    fields.clear();
    super.unregister();
  }

  long stallMillis(int level) {
    return Math.max(1000L, byLevel(getConfig().stallMillisByLevel, level));
  }

  private record Stall(UUID world, int x, int y, int z) {
    boolean near(Loc at, double radius) {
      if (at.world() == null || !at.world().uid().equals(world)) {
        return false;
      }
      double dx = at.x() - (x + 0.5D);
      double dy = at.y() - (y + 0.5D);
      double dz = at.z() - (z + 0.5D);
      return (dx * dx) + (dy * dy) + (dz * dz) <= radius * radius;
    }
  }

  @ConfigDescription("A clock click at a spawner you can see stops it spawning for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the spawner stops at levels 1, 2 and 3, in milliseconds.", impact = "Higher values hold spawners longer.")
    long[] stallMillisByLevel = {30_000L, 60_000L, 90_000L};
    @ConfigDoc(value = "Distance from the spawner within which its spawns are stopped, in blocks.", impact = "Higher values also catch spawns farther from the block.")
    double spawnRadius = 6D;

    public Config() {
      cooldownMillisByLevel = new long[]{120_000L, 90_000L, 60_000L};
    }
  }
}
