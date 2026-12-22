package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.LootPort;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Kinetics leading Discovery, first ability: Sounding Slam. */
class SoundingSlamTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private KineticsBench k;
  private Marks marks;
  private Loot loot;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "discovery", SkillDiscovery.class);
    k.holdMace();
    k.ground("stone");
    k.bench.player.setSneaking(true);
    marks = new Marks();
    loot = new Loot();
    AdaptPorts.install(MarkPort.class, marks);
    AdaptPorts.install(LootPort.class, loot);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    AdaptPorts.uninstall(LootPort.class);
    k.close();
  }

  @Test
  void aSlamOutlinesAnUnopenedDungeonChestAndItsSpawnerBelow() {
    k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    chest(4, Y - 20, 2, true);
    k.bench.world.set(6, Y - 20, 2, "spawner").blockEntity(new BlockPos(6, Y - 20, 2));

    try (KineticsCueSpy spy = new KineticsCueSpy()) {
      slam();
      assertThat(spy.named("sounding_slam")).hasSize(1);
    }

    assertThat(marks.keys).contains(key(4, Y - 20, 2), key(6, Y - 20, 2));
  }

  @Test
  void aPlayerPlacedChestIsNeverOutlined() {
    k.learn(AbilitySlot.FIRST, 3, SoundingSlam.class);
    chest(3, Y, 3, false);

    slam();

    assertThat(marks.keys).doesNotContain(key(3, Y, 3));
  }

  @Test
  void aChestDropsOutOnceItIsOpened() {
    SoundingSlam ability = k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    PairCooldowns.set(ability, 0L);
    chest(4, Y - 10, 2, true);
    slam();
    assertThat(marks.keys).contains(key(4, Y - 10, 2));

    loot.tables.remove(new BlockPos(4, Y - 10, 2));
    marks.keys.clear();
    slam();

    assertThat(marks.keys).doesNotContain(key(4, Y - 10, 2));
  }

  @Test
  void vaultsAndSuspiciousSandShowButOresNever() {
    k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    k.bench.world.set(2, Y - 5, 2, "vault").blockEntity(new BlockPos(2, Y - 5, 2));
    k.bench.world.set(3, Y - 5, 2, "suspicious_sand").blockEntity(new BlockPos(3, Y - 5, 2));
    loot.tables.add(new BlockPos(3, Y - 5, 2));
    k.bench.world.set(5, Y - 5, 2, "diamond_ore");

    slam();

    assertThat(marks.keys).contains(key(2, Y - 5, 2), key(3, Y - 5, 2)).doesNotContain(key(5, Y - 5, 2));
  }

  @Test
  void aStructureThePulseReachesIsBoxed() {
    k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    Box bounds = new Box(20D, Y - 30D, 0D, 40D, Y - 10D, 20D);
    k.bench.world.structuresAt(new ChunkPos(1, 0), List.of(new GeneratedStructure(Id.minecraft("trail_ruins"),
        Id.minecraft("trail_ruins"), bounds)));

    slam();

    assertThat(marks.boxes).anyMatch((Vec3 size) -> size.equals(new Vec3(20D, 20D, 20D)));
  }

  @Test
  void aHigherLevelReachesFarther() {
    SoundingSlam ability = k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    PairCooldowns.set(ability, 0L);
    chest(40, Y - 1, 0, true);
    slam();
    assertThat(marks.keys).doesNotContain(key(40, Y - 1, 0));

    k.bench.kit.learn("kinetics", "discovery", AbilitySlot.FIRST, 2);
    slam();

    assertThat(marks.keys).contains(key(40, Y - 1, 0));
  }

  @Test
  void theScanSpreadsOverTicksNearestChunksFirst() {
    SoundingSlam ability = k.learn(AbilitySlot.FIRST, 3, SoundingSlam.class);
    ability.getConfig().chunksPerTick = 1;
    chest(2, Y - 1, 2, true);
    chest(40, Y - 1, 2, true);

    post();
    k.bench.advance(1);
    assertThat(marks.keys).contains(key(2, Y - 1, 2)).doesNotContain(key(40, Y - 1, 2));

    k.bench.advance(40);
    assertThat(marks.keys).contains(key(40, Y - 1, 2));
  }

  @Test
  void itNeedsASneakAndThenWaitsOutItsCooldown() {
    SoundingSlam ability = k.learn(AbilitySlot.FIRST, 1, SoundingSlam.class);
    chest(4, Y - 10, 2, true);
    k.bench.player.setSneaking(false);
    slam();
    assertThat(marks.keys).isEmpty();

    k.bench.player.setSneaking(true);
    slam();
    assertThat(marks.keys).isNotEmpty();
    assertThat(k.bench.ready(ability)).isFalse();
  }

  private void chest(int x, int y, int z, boolean generated) {
    k.bench.world.set(x, y, z, "chest").blockEntity(new BlockPos(x, y, z));
    if (generated) {
      loot.tables.add(new BlockPos(x, y, z));
    }
  }

  private void slam() {
    post();
    k.bench.advance(40);
  }

  private void post() {
    BlockRef ground = k.bench.world.blockAt(0, Y - 1, 0);
    k.bench.adapt.post(new PlayerInteractEvent(k.bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        k.bench.player.inventory().mainHand(), ground, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private static String key(int x, int y, int z) {
    return "find-" + x + ":" + y + ":" + z;
  }

  /** Generated loot tables by block; anything not listed was placed or already opened. */
  private static final class Loot implements LootPort {
    final Set<BlockPos> tables = ConcurrentHashMap.newKeySet();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public @Nullable Id lootTable(BlockRef container) {
      return tables.contains(new BlockPos(container.x(), container.y(), container.z()))
          ? Id.minecraft("chests/simple_dungeon") : null;
    }
  }

  /** Box marks drawn: single blocks by key, structure boxes by size. */
  private static final class Marks implements MarkPort {
    final List<String> keys = new CopyOnWriteArrayList<>();
    final List<Vec3> boxes = new CopyOnWriteArrayList<>();

    @Override
    public boolean renders(PlayerRef viewer) {
      return true;
    }

    @Override
    public boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style,
                       int durationTicks) {
      if (key.startsWith("structure-")) {
        boxes.add(size);
      } else {
        keys.add(key);
      }
      return true;
    }
  }
}
