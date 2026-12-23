package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerLootGenerateEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.ChunkStructures;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeLoot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Brewing leading Discovery, first ability: Seer's Draught outlines unlooted loot and names the nearest structure. */
class SeersDraughtTest {
  private static final Id TABLE = Id.minecraft("chests/simple_dungeon");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLoot loot;
  private final Marks marks = new Marks();

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillDiscovery.class));
    BrewTestKit.registries(bench.platform);
    loot = FakeLoot.install();
    AdaptPorts.install(MarkPort.class, marks);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(MarkPort.class);
    loot.close();
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void anUnopenedWorldgenChestIsOutlined() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "discovery", AbilitySlot.FIRST, SeersDraught.class);
    worldgen(0, 14, "chest");

    drinkNightVision();
    bench.advance(2);

    assertThat(marks.keys()).contains("loot-0," + Y + ",14");
  }

  @Test
  void theSightOutlivesADrinkThatGivesNightVisionAfterItsEvent() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    bench.handler("brewing", "discovery", AbilitySlot.FIRST, SeersDraught.class);
    worldgen(0, 14, "chest");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "night_vision"));
    bench.player.addEffect(EffectInstance.of(BrewTestKit.NIGHT_VISION, 3600, 0));
    bench.advance(2);

    assertThat(marks.keys()).contains("loot-0," + Y + ",14");
  }

  @Test
  void aPlayerPlacedChestIsNeverOutlined() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    placed(0, 6, "chest");

    drinkNightVision();
    bench.advance(130);

    assertThat(marks.keys()).doesNotContain("loot-0," + Y + ",6");
  }

  @Test
  void aChestOutlineIsRemovedOnceItIsFirstOpened() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    BlockRef chest = worldgen(0, 8, "chest");
    drinkNightVision();
    bench.advance(2);
    assertThat(marks.keys()).contains("loot-0," + Y + ",8");

    loot.rollBrush(chest, bench.player);
    bench.adapt.post(new PlayerLootGenerateEvent(bench.player, chest.center()));
    marks.shown.clear();
    bench.advance(130);

    assertThat(marks.cleared).contains("loot-0," + Y + ",8");
    assertThat(marks.keys()).doesNotContain("loot-0," + Y + ",8");
  }

  @Test
  void spawnersAndVaultsAreOutlined() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    placed(4, 4, "spawner");
    placed(-4, 4, "vault");

    drinkNightVision();
    bench.advance(2);

    assertThat(marks.keys()).contains("loot-4," + Y + ",4", "loot--4," + Y + ",4");
  }

  @Test
  void aHigherLevelSeesLootFartherAway() {
    worldgen(0, 28, "barrel");
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    drinkNightVision();
    bench.advance(2);
    assertThat(marks.keys()).doesNotContain("loot-0," + Y + ",28");

    bench.kit.learn("brewing", "discovery", AbilitySlot.FIRST, 2);
    drinkNightVision();
    bench.advance(2);

    assertThat(marks.keys()).contains("loot-0," + Y + ",28");
  }

  @Test
  void anotherBrewShowsNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    worldgen(0, 6, "chest");

    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "swiftness"));
    bench.advance(80);

    assertThat(marks.keys()).isEmpty();
  }

  @Test
  void someoneElsesNightVisionShowsNothing() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    worldgen(0, 6, "chest");
    bench.player.addEffect(EffectInstance.of(BrewTestKit.NIGHT_VISION, 3600, 0));

    BrewTestKit.drink(bench, Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("night_vision")));
    bench.advance(80);

    assertThat(marks.keys()).isEmpty();
  }

  @Test
  void noMoreThanSixtyFourMarkersShowAtOnce() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 3);
    for (int x = -9; x <= 9; x++) {
      for (int z = 2; z <= 6; z++) {
        placed(x, z, "spawner");
      }
    }

    drinkNightVision();
    bench.advance(1);

    assertThat(marks.shown).hasSize(64);
  }

  @Test
  void theSightEndsWithTheNightVision() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    worldgen(0, 6, "chest");
    drinkNightVision();
    bench.advance(2);

    bench.player.removeEffect(BrewTestKit.NIGHT_VISION);
    marks.shown.clear();
    bench.advance(130);

    assertThat(marks.shown).isEmpty();
  }

  @Test
  void theStructureSearchRunsOnceAMinuteUnlessYouMoveSixtyFourBlocks() {
    bench.ability("brewing", "discovery", AbilitySlot.FIRST, 1);
    DiscoverySixthSense sense = sixthSense();
    structure(new ChunkPos(0, -3), "village_plains", "jigsaw", 2D, -36D);

    drinkNightVision();
    tickUntil(sense, () -> lastBar().contains("Village Plains"));
    assertThat(lastBar()).contains("Village Plains").contains("north").doesNotContain("south");

    structure(new ChunkPos(1, 0), "desert_pyramid", "desert_pyramid", 20D, 2D);
    for (int tick = 0; tick < 600; tick++) {
      sense.onTick();
      bench.advance(1);
    }
    assertThat(lastBar()).contains("Village Plains");

    bench.player.teleport(new Loc(bench.world, 66.5D, Y, 0.5D), null);
    tickUntil(sense, () -> lastBar().contains("Desert Pyramid"));
    assertThat(lastBar()).contains("Desert Pyramid");
  }

  private DiscoverySixthSense sixthSense() {
    for (Adaptation<?> adaptation : SkillHost.ownedAdaptations(bench.registry.getSkill("discovery"))) {
      if (adaptation instanceof DiscoverySixthSense sense) {
        return sense;
      }
    }
    throw new AssertionError("no Sixth Sense");
  }

  private void tickUntil(DiscoverySixthSense sense, BooleanSupplier done) {
    for (int tick = 0; tick < 400 && !done.getAsBoolean(); tick++) {
      sense.onTick();
      bench.advance(1);
    }
  }

  private void drinkNightVision() {
    bench.player.addEffect(EffectInstance.of(BrewTestKit.NIGHT_VISION, 3600, 0));
    BrewTestKit.drink(bench, BrewTestKit.brewed(bench.player, Potions.Type.REGULAR, "night_vision"));
  }

  private BlockRef worldgen(int x, int z, String type) {
    BlockRef block = placed(x, z, type);
    loot.container(block, TABLE);
    return block;
  }

  private BlockRef placed(int x, int z, String type) {
    bench.world.set(x, Y, z, type).blockEntity(new BlockPos(x, Y, z));
    return bench.world.blockAt(x, Y, z);
  }

  private void structure(ChunkPos chunk, String id, String type, double x, double z) {
    ChunkStructures structures = mock(ChunkStructures.class);
    when(structures.starts()).thenReturn(List.of(new GeneratedStructure(Id.minecraft(id), Id.minecraft(type),
        new Box(x - 2D, Y, z - 2D, x + 2D, Y + 4D, z + 2D))));
    when(structures.references()).thenReturn(List.of());
    bench.world.generated(chunk, CompletableFuture.completedFuture(structures));
  }

  private String lastBar() {
    List<String> bars = bench.player.actionBars();
    return bars.isEmpty() ? "" : bars.getLast();
  }

  private static final class Marks implements MarkPort {
    private final List<String> shown = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> cleared = Collections.synchronizedSet(new HashSet<>());

    @Override
    public boolean renders(PlayerRef viewer) {
      return true;
    }

    @Override
    public boolean box(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size, MarkStyle style, int ticks) {
      shown.add(key);
      return true;
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
      cleared.add(key);
    }

    private Set<String> keys() {
      synchronized (shown) {
        return new HashSet<>(shown);
      }
    }
  }
}
