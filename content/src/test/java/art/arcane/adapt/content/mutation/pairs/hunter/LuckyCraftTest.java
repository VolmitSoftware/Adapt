package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Crafting, second ability: Lucky Craft gives plain gear a second Masterwork chance after a hit. */
class LuckyCraftTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private LuckyCraft lucky;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "crafting", SkillCrafting.class);
    hunter.learn(AbilitySlot.SECOND, 1);
    hunter.bench.upgrade("crafting", GrandArtisan.class, 1);
    lucky = hunter.bench.handler("hunter", "crafting", AbilitySlot.SECOND, LuckyCraft.class);
    lucky.getConfig().chanceByLevel = new double[]{1D, 1D, 1D};
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void gearCraftedSoonAfterALuckyHitComesOutMasterwork() {
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(CraftingMasterwork.bonus(craft("iron_pickaxe"))).isNotNull();
  }

  @Test
  void theTopLevelForgesTooWithoutAPlainFirstRoll() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(CraftingMasterwork.bonus(craft("iron_pickaxe"))).isNotNull();
  }

  @Test
  void aStickStaysAStick() {
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(craft("stick").type()).isEqualTo(Id.minecraft("stick"));
  }

  private ItemRef craft(String type) {
    return craft(FakeItem.tool(type, 250));
  }

  private ItemRef craft(ItemRef result) {
    CraftItemEvent event = new CraftItemEvent(hunter.bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, result, FakeItem.empty(), Id.minecraft("crafted"), CraftItemEvent.RecipeKind.SHAPED,
        List.of());
    return hunter.bench.adapt.post(event).currentItem();
  }
}
