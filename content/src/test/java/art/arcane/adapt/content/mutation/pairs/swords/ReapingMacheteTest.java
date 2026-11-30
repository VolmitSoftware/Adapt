package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Herbalism, first ability: Reaping Machete reaps ripe crops with the Machete swing. */
class ReapingMacheteTest {
  @TempDir
  Path data;

  private HoningBench swords;

  @BeforeEach
  void start() {
    swords = new HoningBench(data, SkillHerbalism.class);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSwingReapsARipeCropIntoTheInventory() {
    swords.ability("herbalism", AbilitySlot.FIRST, 1);
    swords.bench.handler("swords", "herbalism", AbilitySlot.FIRST, ReapingMachete.class);
    swords.machete(3);
    BlockPos center = swords.swingCenter();
    swords.bench.world.set(center, FakeBlockState.of("wheat").with("age", "7"));

    swords.swing();

    assertThat(swords.bench.count(Id.minecraft("wheat"))).isEqualTo(1);
  }

  @Test
  void anUnripeCropIsLeftToGrow() {
    swords.ability("herbalism", AbilitySlot.FIRST, 3);
    swords.machete(3);
    BlockPos center = swords.swingCenter();
    swords.bench.world.set(center, FakeBlockState.of("wheat").with("age", "3"));

    swords.swing();

    assertThat(swords.block(center).state().age()).isEqualTo(3);
    assertThat(swords.bench.count(Id.minecraft("wheat"))).isZero();
  }

  @Test
  void aReplantTakesOneSeedFromTheHarvest() {
    List<ItemRef> drops = new ArrayList<>(List.of(new FakeItem(Id.minecraft("wheat"), 1),
        new FakeItem(Id.minecraft("wheat_seeds"), 2)));

    assertThat(ReapingMachete.takeSeed(drops, Id.minecraft("wheat_seeds"))).isTrue();
    assertThat(drops.get(1).amount()).isEqualTo(1);
    assertThat(ReapingMachete.takeSeed(drops, Id.minecraft("carrot"))).isFalse();
  }
}
