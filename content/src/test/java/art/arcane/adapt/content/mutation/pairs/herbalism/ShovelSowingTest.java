package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Excavation, second ability: Shovel Sowing tills dirt with a hotbar shovel and plants seeds. */
class ShovelSowingTest {
  private static final Id WHEAT = Id.minecraft("wheat");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillExcavation.class));
    for (int x = -2; x <= 8; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("dirt"));
      }
    }
    bench.player.holding(new FakeItem(Id.minecraft("wheat_seeds"), 64));
    bench.player.inventory().setItem(3, FakeItem.tool("iron_shovel", 250));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSneakClickTillsAndSowsFourTilesAtTheFirstLevel() {
    learn(1);

    sow();

    assertThat(planted()).isEqualTo(4);
    assertThat(bench.player.inventory().item(3).damage()).isEqualTo(4);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelSowsTwelveTiles() {
    learn(3);

    sow();

    assertThat(planted()).isEqualTo(12);
  }

  @Test
  void withoutAShovelNothingIsSown() {
    learn(3);
    bench.player.inventory().setItem(3, FakeItem.empty());

    sow();

    assertThat(planted()).isZero();
  }

  private void learn(int level) {
    bench.ability("herbalism", "excavation", AbilitySlot.SECOND, level);
    assertThat(bench.handler("herbalism", "excavation", AbilitySlot.SECOND, ShovelSowing.class)).isNotNull();
    bench.upgrade("herbalism", Wildgrowth.class, 1);
  }

  private void sow() {
    HerbalismG3Tests.click(bench, bench.world.blockAt(4, SignatureBench.Y - 1, 0));
  }

  private int planted() {
    int planted = 0;
    for (int x = -2; x <= 8; x++) {
      for (int z = -4; z <= 4; z++) {
        planted += bench.world.blockAt(x, SignatureBench.Y, z).type().equals(WHEAT) ? 1 : 0;
      }
    }
    return planted;
  }
}
