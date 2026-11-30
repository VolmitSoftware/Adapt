package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillAxes;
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

class UndercutTrunkTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillAxes.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "axes", AbilitySlot.SECOND, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "axes", AbilitySlot.SECOND, UndercutTrunk.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aShaftBesideATrunkFellsTheTreeIntoTheInventoryAndLeavesTheStump() {
    tree();
    learn(1);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(1, 61, 0).type()).isEqualTo(Id.minecraft("oak_log"));
    assertThat(bench.world.blockAt(1, 63, 0).isAir()).isTrue();
    assertThat(bench.count(Id.minecraft("oak_log"))).isEqualTo(4);
  }

  @Test
  void logsWithoutLeavesAreNoTree() {
    tree();
    bench.world.set(1, 66, 0, "air");
    learn(3);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(1, 63, 0).type()).isEqualTo(Id.minecraft("oak_log"));
  }

  private void tree() {
    for (int y = 61; y <= 65; y++) {
      bench.world.set(1, y, 0, "oak_log");
    }
    bench.world.set(1, 66, 0, "oak_leaves");
  }
}
