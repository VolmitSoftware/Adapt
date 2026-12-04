package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.GeneratedStructure;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** First visits as a pair ability sees them: each structure counts once, whatever its piece type. */
class FirstSightTest {
  private static final Id JIGSAW = Id.minecraft("jigsaw");

  @TempDir
  Path data;

  private SignatureBench bench;
  private PlayerProfile profile;
  private FirstSight sight;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class));
    profile = PlayerApi.profile(bench.profile);
    sight = new FirstSight("first-sight-test");
    DiscoveryBench.seeded(bench, "first-sight-test");
    profile.addStat("discovery.pairs.first-sight-test.biome." + bench.world.blockAt(bench.player.location()).biome(), 1);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void twoStructuresOfOneTypeAreEachAFirstVisit() {
    standIn(Id.minecraft("village_plains"));
    assertThat(sight.check(profile, bench.player)).isNotNull();

    standIn(Id.minecraft("pillager_outpost"));
    FirstSight.Visit visit = sight.check(profile, bench.player);

    assertThat(visit).isNotNull();
    assertThat(visit.type()).isEqualTo(Id.minecraft("pillager_outpost"));
  }

  @Test
  void aStructureTrailblazerAlreadyFoundIsNoFirstVisit() {
    profile.addStat("discovery.trailblazer.structure.minecraft:village_plains", 1);
    standIn(Id.minecraft("village_plains"));

    assertThat(sight.check(profile, bench.player)).isNull();
  }

  private void standIn(Id structure) {
    bench.world.structuresAt(new ChunkPos(0, 0), List.of(new GeneratedStructure(structure, JIGSAW,
        new Box(-10D, 0D, -10D, 10D, 120D, 10D))));
  }
}
