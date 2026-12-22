package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Discovery, first ability: Deep Survey reads structures, spawners and debris on each Quarry Sense scan. */
class DeepSurveyTest {
  private static final Id TRIAL = Id.minecraft("trial_chambers");

  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryDisplays displays;
  private String channel;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillDiscovery.class));
    bench.kit.mutate("pickaxe", "discovery");
    PickaxeKit.learn(bench, "pickaxe", PickaxeQuarrySense.class, 1);
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250));
    bench.player.setSneaking(true);
    displays = DiscoveryDisplays.install();
    bench.world.set(3, 60, 0, "diamond_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.FIRST, level);
    channel = bench.handler("pickaxe", "discovery", AbilitySlot.FIRST, DeepSurvey.class).getId().toString();
  }

  private void structure(int chunkX, double minX, Id kind) {
    bench.world.structuresAt(new ChunkPos(chunkX, 0),
        List.of(new GeneratedStructure(kind, Id.minecraft("jigsaw"), new Box(minX, 50, 0, minX + 10, 70, 10))));
  }

  private void scan() {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** The scan runs on worker time, so let real time pass while the ticks advance. */
  private void settle(boolean expect) {
    for (int round = 0; round < 1200; round++) {
      bench.advance(2);
      if (expect && !displays.on(channel).isEmpty() && round > 10) {
        break;
      }
      if (!expect && round > 80) {
        break;
      }
      pause();
    }
  }

  private static void pause() {
    try {
      Thread.sleep(25L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  private void scanAndWait() {
    scan();
    settle(true);
  }

  private void scanAndSettle() {
    scan();
    settle(false);
  }

  private long blocks(String path) {
    return displays.on(channel).stream().filter((DiscoveryDisplays.Shown shown) -> shown.block().path().equals(path)).count();
  }

  @Test
  void aTrialChamberWithinTheLevelRadiusIsOutlinedAndNamed() {
    learn(1);
    structure(1, 20, TRIAL);

    scanAndWait();

    assertThat(displays.keys(channel)).anyMatch((String key) -> key.startsWith("structure-minecraft:trial_chambers-20:50:0"));
    assertThat(bench.player.actionBars()).anyMatch((String line) -> line.contains("Trial Chambers"));
  }

  @Test
  void aStructureBeyondTheLevelRadiusIsLeftOut() {
    structure(2, 40, TRIAL);
    learn(1);

    scanAndSettle();

    assertThat(displays.keys(channel)).noneMatch((String key) -> key.startsWith("structure-"));
  }

  @Test
  void aHigherLevelOutlinesFartherStructures() {
    structure(2, 40, TRIAL);
    learn(3);

    scanAndWait();

    assertThat(displays.keys(channel)).anyMatch((String key) -> key.startsWith("structure-minecraft:trial_chambers-40:"));
  }

  @Test
  void anUnloadedChunkIsNeverRead() {
    learn(1);
    structure(1, 20, TRIAL);
    bench.world.unloadChunk(1, 0);

    scanAndSettle();

    assertThat(displays.keys(channel)).noneMatch((String key) -> key.startsWith("structure-"));
    assertThat(bench.world.generatedRequests()).isEmpty();
  }

  @Test
  void ancientDebrisShowsOnlyWithinTheOreRadius() {
    learn(1);
    bench.handler("pickaxe", "discovery", AbilitySlot.FIRST, DeepSurvey.class).getConfig().oreRadiusByLevel = new int[]{4, 6, 6};
    bench.world.set(3, 60, 1, "ancient_debris");
    bench.world.set(5, 60, 1, "ancient_debris");

    scanAndWait();

    assertThat(displays.keys(channel)).contains("ore-3:60:1").doesNotContain("ore-5:60:1");
  }

  @Test
  void aHigherLevelReadsDebrisFarther() {
    learn(2);
    bench.handler("pickaxe", "discovery", AbilitySlot.FIRST, DeepSurvey.class).getConfig().oreRadiusByLevel = new int[]{4, 6, 6};
    bench.world.set(5, 60, 1, "ancient_debris");

    scanAndWait();

    assertThat(displays.keys(channel)).contains("ore-5:60:1");
  }

  @Test
  void aSpawnerWithinTheOreRadiusIsMarked() {
    learn(1);
    bench.world.set(4, 60, 0, "spawner");

    scanAndWait();

    assertThat(blocks("spawner")).isEqualTo(1);
  }

  @Test
  void atMostTwelveOfEachKindAreOutlined() {
    learn(3);
    for (int index = 0; index < 20; index++) {
      bench.world.set(1 + (index % 4), 58 + (index / 4), 1 + (index % 3), "spawner");
    }
    bench.world.structuresAt(new ChunkPos(1, 0), java.util.stream.IntStream.range(0, 16).mapToObj((int index) ->
        new GeneratedStructure(Id.minecraft("village_plains"), Id.minecraft("jigsaw"),
            new Box(16 + index, 50, 0, 17 + index, 70, 10))).toList());

    scanAndWait();

    assertThat(blocks("spawner")).isEqualTo(12);
    assertThat(displays.keys(channel).stream().filter((String key) -> key.startsWith("structure-")).count()).isEqualTo(12);
  }

  @Test
  void aSecondScanInsideQuarrySensesCooldownReadsNothing() {
    learn(1);
    bench.world.set(4, 60, 0, "spawner");
    scanAndWait();
    int first = displays.on(channel).size();

    scanAndSettle();

    assertThat(first).isPositive();
    assertThat(displays.on(channel)).hasSize(first);
  }

  @Test
  void withoutTheAbilityTheGroundStaysHidden() {
    bench.world.set(4, 60, 0, "spawner");
    channel = "none";

    scanAndSettle();

    assertThat(displays.shown).noneMatch((DiscoveryDisplays.Shown shown) -> shown.block().path().equals("spawner"));
  }
}
