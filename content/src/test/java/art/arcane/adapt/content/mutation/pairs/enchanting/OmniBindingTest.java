package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Excavation, second ability: Omni Binding enchants the tools inside an OMNI tool. */
class OmniBindingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final OmniTool OMNI = new OmniTool();

  @Test
  void theBookEnchantsTheShowingToolAndIsUsedUp() {
    bench.ability("enchanting", "excavation", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "excavation", AbilitySlot.SECOND, OmniBinding.class)).isNotNull();

    InventoryClickEvent click = Moves.bookClick(bench, omni(), Moves.book("unbreaking", 2));

    assertThat(click.isCancelled()).isTrue();
    assertThat(click.cursor().isEmpty()).isTrue();
    assertThat(OMNI.getRealItem(click.currentItem()).enchantments()).containsEntry(UNBREAKING, 2);
    assertThat(OMNI.isMultiItem(click.currentItem())).isTrue();
  }

  @Test
  void aBookTheShowingToolCannotTakeStillBindsTheToolsInside() {
    bench.ability("enchanting", "excavation", AbilitySlot.SECOND, 3);
    bench.platform.items().unsupported(Id.minecraft("sharpness"), Id.minecraft("iron_pickaxe"));

    InventoryClickEvent click = Moves.bookClick(bench, omni(), Moves.book("sharpness", 3));

    assertThat(click.isCancelled()).isTrue();
    assertThat(click.cursor().isEmpty()).isTrue();
    assertThat(OMNI.getRealItem(click.currentItem()).enchantments()).doesNotContainKey(Id.minecraft("sharpness"));
  }

  @Test
  void aPlainToolIsLeftToQuickClickEnchant() {
    bench.ability("enchanting", "excavation", AbilitySlot.SECOND, 3);

    InventoryClickEvent click = Moves.bookClick(bench, FakeItem.tool("iron_pickaxe", 250), Moves.book("unbreaking", 2));

    assertThat(click.isCancelled()).isFalse();
    assertThat(click.currentItem().enchantments()).isEmpty();
  }

  @Test
  void theBoundListNamesToolsAndEnchantmentsInTheClientLanguage() {
    ItemRef pickaxe = FakeItem.tool("iron_pickaxe", 250).enchant("efficiency", 3);
    ItemRef shovel = FakeItem.tool("iron_shovel", 250);
    ItemRef axe = FakeItem.tool("iron_axe", 250).enchant("unbreaking", 2);

    assertThat(OmniBinding.boundList(pickaxe, List.of(shovel, axe)).split("\n")).containsExactly(
        "<gray><lang:item.minecraft.iron_pickaxe>: <lang:enchantment.minecraft.efficiency> 3</gray>",
        "<gray><lang:item.minecraft.iron_axe>: <lang:enchantment.minecraft.unbreaking> 2</gray>");
  }

  private static ItemRef omni() {
    return OMNI.build(FakeItem.tool("iron_pickaxe", 250), FakeItem.tool("iron_axe", 250), FakeItem.tool("iron_shovel", 250));
  }
}
