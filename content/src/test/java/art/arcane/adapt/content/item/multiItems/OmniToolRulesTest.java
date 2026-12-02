package art.arcane.adapt.content.item.multiItems;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.ToolRule;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OmniToolRulesTest {
  @Test
  void rulesMineWithTheBestOfEachKindAndDenyWhatThePickaxeCannotDrop() {
    List<ItemRef> parts = List.of(FakeItem.of("iron_pickaxe"), FakeItem.of("diamond_axe"), FakeItem.of("stone_axe"),
        FakeItem.of("golden_shovel"), FakeItem.of("diamond_sword"));

    List<ToolRule> rules = OmniTool.rules(parts);

    assertThat(rules).containsExactly(
        ToolRule.deniesDrops(Id.minecraft("incorrect_for_iron_tool")),
        ToolRule.minesAndDrops(Id.minecraft("mineable/pickaxe"), 6.0F),
        ToolRule.minesAndDrops(Id.minecraft("mineable/axe"), 8.0F),
        ToolRule.minesAndDrops(Id.minecraft("mineable/shovel"), 12.0F));
  }

  @Test
  void aGoldenPickaxeDeniesByTheGoldTag() {
    assertThat(OmniTool.rules(List.of(FakeItem.of("golden_pickaxe"))).get(0))
        .isEqualTo(ToolRule.deniesDrops(Id.minecraft("incorrect_for_gold_tool")));
  }

  @Test
  void noDiggingToolMeansNoRules() {
    assertThat(OmniTool.rules(List.of(FakeItem.of("diamond_sword"), FakeItem.of("flint_and_steel")))).isEmpty();
  }
}
