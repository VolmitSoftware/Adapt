package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Excavation, second ability: Clay Thrift hands back soft ground from crafts. */
class ClayThriftTest {
  private static final Id SANDSTONE = Id.minecraft("sandstone");

  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void sandstoneCanHandBackASand() {
    ClayThrift thrift = craft.ability(AbilitySlot.SECOND, 1, ClayThrift.class);
    thrift.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    sandstone();

    assertThat(craft.bench.count(Id.minecraft("sand"))).isEqualTo(1);
  }

  @Test
  void theLevelChanceGatesTheRefund() {
    ClayThrift thrift = craft.ability(AbilitySlot.SECOND, 3, ClayThrift.class);
    thrift.getConfig().chanceByLevel = new double[]{1D, 1D, 0D};

    sandstone();

    assertThat(craft.bench.count(Id.minecraft("sand"))).isZero();
  }

  @Test
  void hardMaterialsHandNothingBack() {
    ClayThrift thrift = craft.ability(AbilitySlot.SECOND, 1, ClayThrift.class);
    thrift.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};

    craft.craft(CraftingBench.item("stone_bricks", 4), Id.minecraft("stone_bricks"), CraftingBench.item("stone"),
        CraftingBench.item("stone"), CraftingBench.item("stone"), CraftingBench.item("stone"));

    assertThat(craft.bench.count(Id.minecraft("stone"))).isZero();
  }

  @Test
  void aClickThatMakesNothingDoesNotGiveSand() {
    var thrift = craft.ability(AbilitySlot.SECOND, 3, ClayThrift.class);
    thrift.getConfig().chanceByLevel = new double[]{1D};
    craft.shiftCraft(CraftingBench.item("sandstone"), SANDSTONE, CraftingBench.item("sand"), CraftingBench.item("sand"),
        CraftingBench.item("sand"), CraftingBench.item("sand"));
    craft.bench.advance(2);
    assertThat(craft.bench.count(Id.minecraft("sand"))).isZero();
  }

  private void sandstone() {
    craft.take(CraftingBench.item("sandstone"), SANDSTONE, CraftingBench.item("sand"), CraftingBench.item("sand"),
        CraftingBench.item("sand"), CraftingBench.item("sand"));
  }
}
