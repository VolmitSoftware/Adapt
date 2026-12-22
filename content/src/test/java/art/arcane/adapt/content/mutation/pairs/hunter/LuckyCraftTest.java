package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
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

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Crafting, second ability: Lucky Craft gives plain gear a second Masterwork chance after a hit. */
class LuckyCraftTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private LuckyCraft lucky;
  private Runnable restore = () -> {
  };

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
    restore.run();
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

  @Test
  void gearCraftedFourMinutesAfterAHitStillRolls() throws ReflectiveOperationException {
    noPlainRolls();
    HunterBench.Clock clock = hunter.clock();
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    clock.advance(240_000L);

    assertThat(CraftingMasterwork.bonus(craft("iron_pickaxe"))).isNotNull();
  }

  @Test
  void gearCraftedSixMinutesAfterAHitDoesNot() throws ReflectiveOperationException {
    noPlainRolls();
    HunterBench.Clock clock = hunter.clock();
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    clock.advance(360_000L);

    assertThat(CraftingMasterwork.bonus(craft("iron_pickaxe"))).isNull();
  }

  /** Masterwork's own roll never lands, so any Masterwork bonus comes from Lucky Craft. Undone in {@link #stop}. */
  private void noPlainRolls() throws ReflectiveOperationException {
    CraftingMasterwork masterwork = PairAbility.owned(CraftingMasterwork.ID, CraftingMasterwork.class);
    Object config = masterwork.getConfig();
    Field max = config.getClass().getDeclaredField("rollChanceMax");
    max.setAccessible(true);
    double was = max.getDouble(config);
    max.setDouble(config, 0D);
    restore = () -> {
      try {
        max.setDouble(config, was);
      } catch (IllegalAccessException impossible) {
        throw new IllegalStateException(impossible);
      }
    };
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
