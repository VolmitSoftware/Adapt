package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SurveyBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillDiscovery.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "discovery", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "discovery", AbilitySlot.THIRD, SurveyBurrow.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aShaftNearAStructureRunsOnAsASlopingTunnelTowardIt() {
    ground();
    bench.world.structuresAt(new art.arcane.adapt.platform.value.ChunkPos(0, 0), List.of(
        new art.arcane.adapt.platform.world.GeneratedStructure(Id.minecraft("trial_chambers"), Id.minecraft("jigsaw"),
            new art.arcane.adapt.platform.value.Box(10D, 40D, 0D, 14D, 50D, 4D))));
    learn(1);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(1, 55, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(2, 54, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(2, 55, 0).isAir()).isTrue();
  }

  @Test
  void withNoStructureAroundTheShaftGoesStraightDown() {
    ground();
    learn(3);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(1, 55, 0).type()).isEqualTo(Id.minecraft("dirt"));
  }

  private void ground() {
    for (int x = 1; x <= 9; x++) {
      for (int y = 48; y <= 56; y++) {
        for (int z = -1; z <= 2; z++) {
          bench.world.set(x, y, z, "dirt");
        }
      }
    }
  }
}
