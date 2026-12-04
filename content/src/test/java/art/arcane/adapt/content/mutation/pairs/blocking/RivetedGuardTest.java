package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Crafting, first ability: Riveted Guard spends planks and iron on shield wear. */
class RivetedGuardTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "crafting", SkillCrafting.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aNuggetCanTakeTheWear() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("iron_nugget"), 64));
    int paid = 0;
    for (int hit = 0; hit < 40; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isBetween(8, 36);
    assertThat(carried("iron_nugget")).isEqualTo(64 - paid);
  }

  @Test
  void planksPayAtTheFirstLevelToo() {
    shield.ability(AbilitySlot.FIRST, 1, RivetedGuard.class);
    shieldWith(0);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("oak_planks"), 64));
    int paid = 0;
    for (int hit = 0; hit < 80; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    assertThat(paid).isPositive();
    assertThat(carried("oak_planks")).isEqualTo(64 - paid);
  }

  @Test
  void aTunedMasterworkShieldMendsWhenAMaterialTakesTheWear() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    ItemRef tuned = Forging.mark(FakeItem.tool("shield", 336), 40);
    tuned.setDamage(100);
    shield.bench.player.inventory().setOffHand(tuned);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("iron_nugget"), 64));
    int paid = 0;
    for (int hit = 0; hit < 20 && paid == 0; hit++) {
      paid += wear(2).damage() == 0 ? 1 : 0;
    }

    shield.bench.advance(2);

    assertThat(paid).isEqualTo(1);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(100 - 20);
  }

  @Test
  void withoutMaterialsTheShieldWears() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    shieldWith(0);
    for (int hit = 0; hit < 20; hit++) {
      assertThat(wear(2).damage()).isEqualTo(2);
    }
  }

  @Test
  void aShieldYouCraftCanRollMasterworkWithGrandArtisan() {
    shield.ability(AbilitySlot.FIRST, 1, RivetedGuard.class);
    GrandArtisan artisan = (GrandArtisan) shield.bench.registry.getAdaptation(GrandArtisan.ID);
    shield.bench.profile.getData().getSkillLine("crafting").setAdaptation(artisan, artisan.getMaxLevel());
    int masterwork = 0;
    for (int craft = 0; craft < 40; craft++) {
      ItemRef made = craftShield().currentItem();
      masterwork += Forging.isMasterwork(made) ? 1 : 0;
      assertThat(made.amount()).isEqualTo(1);
    }

    assertThat(masterwork).isPositive();
  }

  @Test
  void withoutMasterworkACraftedShieldStaysPlain() {
    shield.ability(AbilitySlot.FIRST, 3, RivetedGuard.class);
    for (int craft = 0; craft < 20; craft++) {
      assertThat(Forging.isMasterwork(craftShield().currentItem())).isFalse();
    }
  }

  private CraftItemEvent craftShield() {
    List<ItemRef> grid = new ArrayList<>();
    for (int cell = 0; cell < 9; cell++) {
      grid.add(cell == 1 ? new FakeItem(Id.minecraft("iron_ingot"), 1) : new FakeItem(Id.minecraft("oak_planks"), 1));
    }
    return shield.bench.adapt.post(new CraftItemEvent(shield.bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.tool("shield", 336), FakeItem.empty(), Id.minecraft("shield"),
        CraftItemEvent.RecipeKind.SHAPED, grid));
  }

  private FakeItem shieldWith(int damage) {
    FakeItem shield = FakeItem.tool("shield", 336);
    shield.setDamage(damage);
    shield().bench.player.inventory().setOffHand(shield);
    return shield;
  }

  private PlayerItemDamageEvent wear(int amount) {
    return shield().bench.adapt.post(new PlayerItemDamageEvent(shield().bench.player, shield().bench.player.inventory().offHand(), amount, amount));
  }

  private int carried(String item) {
    return shield().bench.count(Id.minecraft(item));
  }

  private ShieldBench shield() {
    return shield;
  }
}
