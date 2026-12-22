package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Stepping into a generated structure instance after being away from it for a while. */
class StructureEntriesTest {
  private static final long WINDOW = 1_200_000L;
  private static final GeneratedStructure VILLAGE = new GeneratedStructure(Id.minecraft("village_plains"),
      Id.minecraft("jigsaw"), new Box(-8D, 50D, -8D, 8D, 80D, 8D));
  private static final GeneratedStructure PYRAMID = new GeneratedStructure(Id.minecraft("desert_pyramid"),
      Id.minecraft("jigsaw"), new Box(9D, 50D, -8D, 15D, 80D, 8D));

  @TempDir
  Path data;

  private SignatureBench bench;
  private StructureEntries entries;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
    bench.platform.world().structuresAt(new ChunkPos(0, 0), List.of(VILLAGE, PYRAMID));
    Map<UUID, Map<String, Long>> state = new ConcurrentHashMap<>();
    entries = new StructureEntries(state);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStepIntoAStructureIsAnEntry() {
    stand(0.5D);

    assertThat(entries.entered(bench.player, 1_000L, WINDOW)).isEqualTo(VILLAGE);
  }

  @Test
  void stayingInsideIsNoSecondEntry() {
    stand(0.5D);
    entries.entered(bench.player, 1_000L, WINDOW);

    assertThat(entries.entered(bench.player, 1_500L, WINDOW)).isNull();
  }

  @Test
  void comingBackWithinTheWindowIsNoEntry() {
    stand(0.5D);
    entries.entered(bench.player, 1_000L, WINDOW);
    stand(30.5D);
    entries.entered(bench.player, 2_000L, WINDOW);

    stand(0.5D);

    assertThat(entries.entered(bench.player, 2_000L + WINDOW / 2, WINDOW)).isNull();
  }

  @Test
  void comingBackAfterTheWindowIsAnEntry() {
    stand(0.5D);
    entries.entered(bench.player, 1_000L, WINDOW);
    stand(30.5D);
    entries.entered(bench.player, 2_000L, WINDOW);

    stand(0.5D);

    assertThat(entries.entered(bench.player, 2_000L + WINDOW + 1L, WINDOW)).isEqualTo(VILLAGE);
  }

  @Test
  void anotherStructureIsItsOwnEntry() {
    stand(0.5D);
    entries.entered(bench.player, 1_000L, WINDOW);

    stand(12.5D);

    assertThat(entries.entered(bench.player, 1_500L, WINDOW)).isEqualTo(PYRAMID);
  }

  @Test
  void openGroundIsNoEntry() {
    stand(30.5D);

    assertThat(entries.entered(bench.player, 1_000L, WINDOW)).isNull();
  }

  private void stand(double x) {
    bench.player.moveTo(new Loc(bench.world, x, SignatureBench.Y, 0.5D));
  }
}
