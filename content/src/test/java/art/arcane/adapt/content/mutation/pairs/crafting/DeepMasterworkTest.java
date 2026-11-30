package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeDeepCore;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Pickaxe, second ability: Deep Masterwork speeds Masterwork pickaxes on deepslate. */
class DeepMasterworkTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillPickaxes.class, "pickaxe");
    craft.bench.world.set(new BlockPos(0, 61, 2), FakeBlockState.of("deepslate"));
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aMasterworkPickaxeOnDeepslateGetsFaster() {
    craft.ability(AbilitySlot.SECOND, 1, DeepMasterwork.class);
    craft.learn("pickaxe", "pickaxe/deep_core", 1, PickaxeDeepCore.class);
    dig(FakeItem.tool("iron_pickaxe", 250));
    double before = craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    dig(Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30));

    assertThat(craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(before);
  }

  @Test
  void aPlainPickaxeGetsNothingExtra() {
    craft.ability(AbilitySlot.SECOND, 3, DeepMasterwork.class);
    craft.learn("pickaxe", "pickaxe/deep_core", 1, PickaxeDeepCore.class);
    dig(FakeItem.tool("iron_pickaxe", 250));
    double before = craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    dig(FakeItem.tool("iron_pickaxe", 250));

    assertThat(craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void withoutDeepCoreTheMasterworkPickaxeIsNotBoosted() {
    craft.ability(AbilitySlot.SECOND, 3, DeepMasterwork.class);
    double before = craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    dig(Forging.mark(FakeItem.tool("iron_pickaxe", 250), 30));

    assertThat(craft.bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  private void dig(ItemRef pickaxe) {
    craft.bench.player.holding(pickaxe);
    craft.bench.adapt.post(new BlockDamageEvent(craft.bench.player, craft.bench.world.blockAt(0, 61, 2), pickaxe, false));
  }
}
