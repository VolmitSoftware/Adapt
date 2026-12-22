package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillPickaxes;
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

class DeepBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillPickaxes.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "pickaxe", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "pickaxe", AbilitySlot.THIRD, DeepBurrow.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void theShaftCutsFourStoneBlocksWithTheHotbarPickaxe() {
    bench.player.inventory().setItem(1, FakeItem.tool("iron_pickaxe", 250));
    for (int y = 50; y <= 53; y++) {
      bench.world.set(0, y, 0, "stone");
    }
    learn(1);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(0, 54, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 53, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 52, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 51, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 50, 0).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void withoutAPickaxeTheShaftStopsAtStone() {
    for (int y = 50; y <= 53; y++) {
      bench.world.set(0, y, 0, "stone");
    }
    learn(3);

    Ground.sink(bench);

    assertThat(bench.world.blockAt(0, 54, 0).type()).isEqualTo(Id.minecraft("stone"));
  }
}
