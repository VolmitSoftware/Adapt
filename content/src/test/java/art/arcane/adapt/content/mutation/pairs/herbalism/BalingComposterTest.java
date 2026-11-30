package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Crafting, third ability: Baling Composter bales produce before the cascade. */
class BalingComposterTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id HAY = Id.minecraft("hay_block");
  private static final Id MELON = Id.minecraft("melon");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillCrafting.class));
    bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void carriedWheatAndLooseMelonsAreBaled() {
    bench.ability("herbalism", "crafting", AbilitySlot.THIRD, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(WHEAT, 18));
    bench.world.dropItem(new Vec3(3.5D, 61D, 1.5D), new FakeItem(Id.minecraft("melon_slice"), 9));

    compost();

    assertThat(bench.count(HAY)).isEqualTo(2);
    assertThat(bench.count(MELON)).isEqualTo(1);
    assertThat(bench.count(WHEAT)).isZero();
  }

  @Test
  void theTopLevelPullsFromFartherAway() {
    bench.ability("herbalism", "crafting", AbilitySlot.THIRD, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.world.dropItem(new Vec3(5.5D, 61D, 1.5D), new FakeItem(Id.minecraft("melon_slice"), 9));

    compost();

    assertThat(bench.count(MELON)).isEqualTo(1);
  }

  @Test
  void lessThanNineWheatStaysLoose() {
    bench.ability("herbalism", "crafting", AbilitySlot.THIRD, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.inventory().addItem(new FakeItem(WHEAT, 8));

    compost();

    assertThat(bench.count(HAY)).isZero();
  }

  private void compost() {
    bench.world.set(new BlockPos(1, 61, 1), FakeBlockState.of("composter").with("level", "0"));
    BlockRef composter = bench.world.blockAt(1, 61, 1);
    HerbalismG1Fixtures.click(bench, composter);
  }
}
