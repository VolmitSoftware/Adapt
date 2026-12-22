package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeLoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Agility leading Discovery, first ability: Lookout Leap marks structures, loot and caves at the top of a high jump. */
class LookoutLeapTest {
  private static final Id TABLE = Id.minecraft("chests/simple_dungeon");

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLoot loot;
  private Marks marks;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
    loot = FakeLoot.install();
    marks = new Marks();
    AdaptPorts.install(ViewerDisplayPort.class, marks);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ViewerDisplayPort.class);
    loot.close();
    bench.close();
  }

  @Test
  void aSprintingHighJumpMarksTheStructureTheLootChestAndTheCaveMouth() {
    learn(1);
    DiscoverySixthSense sense = AgilityParents.learn(bench, "discovery", DiscoverySixthSense.class, 1);
    village(2, 2);
    lootChest(6, 6);
    caveMouth(10, 0);

    leap(true);
    for (int tick = 0; tick < 200 && marks.with("structure-").isEmpty(); tick++) {
      sense.onTick();
      bench.advance(1);
    }

    assertThat(marks.with("loot-")).containsExactly("loot-6," + SignatureBench.Y + ",6");
    assertThat(marks.with("cave-")).containsExactly("cave-11," + SignatureBench.Y + ",0");
    assertThat(marks.with("structure-")).containsExactly("structure-0");
    assertThat(marks.viewers).containsOnly(bench.player.uuid());
    assertThat(marks.ticks).containsOnly(600);
  }

  @Test
  void theLevelWidensHowFarLootIsMarked() {
    learn(1);
    noCooldown();
    lootChest(56, 0);

    leap(true);
    assertThat(marks.with("loot-")).isEmpty();

    bench.kit.learn("agility", "discovery", AbilitySlot.FIRST, 2);
    leap(true);
    assertThat(marks.with("loot-")).containsExactly("loot-56," + SignatureBench.Y + ",0");
  }

  @Test
  void aSecondLeapWaitsForTheCooldown() {
    learn(1);
    lootChest(6, 6);
    LookoutLeap leap = bench.handler("agility", "discovery", AbilitySlot.FIRST, LookoutLeap.class);

    leap(true);
    marks.shown.clear();
    leap(true);

    assertThat(marks.shown).isEmpty();
    assertThat(bench.ready(leap)).isFalse();
  }

  @Test
  void openedOrPlacedChestsAreNotMarked() {
    learn(3);
    lootChest(6, 6);
    bench.world.set(8, SignatureBench.Y, 8, "chest");
    bench.world.set(4, SignatureBench.Y, -4, "barrel");

    leap(true);

    assertThat(marks.with("loot-")).containsExactly("loot-6," + SignatureBench.Y + ",6");
  }

  @Test
  void aHighJumpWithoutASprintMarksNothing() {
    learn(3);
    lootChest(6, 6);

    leap(false);

    assertThat(marks.shown).isEmpty();
  }

  private void leap(boolean sprinting) {
    bench.player.setSprinting(sprinting);
    bench.player.setOnGround(true);
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerJumpEvent(bench.player, bench.player.location()));
    bench.player.setOnGround(false);
    Loc from = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, from.add(0D, -0.1D, 0D)));
    bench.advance(1);
    bench.player.setSneaking(false);
  }

  private void lootChest(int x, int z) {
    bench.world.set(x, SignatureBench.Y, z, "chest");
    loot.container(bench.world.blockAt(x, SignatureBench.Y, z), TABLE);
  }

  /** A walk-in opening at {@code x + 1}: a floor, two blocks of air, a stone roof and ground above it. */
  private void caveMouth(int x, int z) {
    bench.world.set(x, SignatureBench.Y - 1, z, "grass_block");
    bench.world.set(x + 1, SignatureBench.Y - 1, z, "stone");
    bench.world.set(x + 1, SignatureBench.Y + 2, z, "stone");
    bench.world.set(x + 1, SignatureBench.Y + 3, z, "stone");
    bench.world.set(x + 1, SignatureBench.Y + 4, z, "dirt");
  }

  private void village(int chunkX, int chunkZ) {
    ChunkStructures structures = mock(ChunkStructures.class);
    double x = chunkX * 16D;
    double z = chunkZ * 16D;
    when(structures.starts()).thenReturn(List.of(new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"),
        new Box(x, 50D, z, x + 16D, 80D, z + 16D))));
    when(structures.references()).thenReturn(List.of());
    bench.world.generated(new ChunkPos(chunkX, chunkZ), CompletableFuture.completedFuture(structures));
  }

  private void noCooldown() {
    try {
      LookoutLeap leap = bench.handler("agility", "discovery", AbilitySlot.FIRST, LookoutLeap.class);
      Field field = art.arcane.adapt.content.mutation.pairs.PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
      field.setAccessible(true);
      field.set(leap.getConfig(), new long[]{0L, 0L, 0L});
    } catch (ReflectiveOperationException error) {
      throw new AssertionError(error);
    }
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Skyrunner.class, 1);
  }

  /** Records the private marks shown, by key, with their viewer and lifetime. */
  private static final class Marks implements ViewerDisplayPort {
    final List<String> shown = new CopyOnWriteArrayList<>();
    final List<UUID> viewers = new CopyOnWriteArrayList<>();
    final List<Integer> ticks = new CopyOnWriteArrayList<>();

    List<String> with(String prefix) {
      return shown.stream().filter((String key) -> key.startsWith(prefix)).toList();
    }

    private boolean record(String key, PlayerRef viewer, int durationTicks) {
      shown.add(key);
      viewers.add(viewer.uuid());
      ticks.add(durationTicks);
      return true;
    }

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block, Rgb glowColor,
                             int durationTicks) {
      return record(key, viewer, durationTicks);
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block, Rgb glowColor,
                            double thickness, int durationTicks) {
      return record(key, viewer, durationTicks);
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, BlockStateRef block,
                              Rgb glowColor, int durationTicks) {
      return record(key, viewer, durationTicks);
    }

    @Override
    public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                                       Rgb glowColor) {
      return record(key, viewer, 0);
    }

    @Override
    public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
      return shown.contains(key);
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
    }

    @Override
    public void clearChannel(String channel) {
    }
  }
}
