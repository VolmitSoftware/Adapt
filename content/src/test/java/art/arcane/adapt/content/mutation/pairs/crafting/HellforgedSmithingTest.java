package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.nether.NetherFireResist;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareResultEvent;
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

/** Crafting leading Nether, first ability: Hellforged Smithing rolls Masterwork on netherite upgrades. */
class HellforgedSmithingTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillNether.class, "nether");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void theTopLevelAlwaysRollsMasterworkOnTheUpgrade() {
    craft.ability(AbilitySlot.FIRST, 3, HellforgedSmithing.class);
    craft.learn("crafting", "crafting/masterwork", 1, CraftingMasterwork.class);

    assertThat(Forging.isMasterwork(upgrade())).isTrue();
  }

  @Test
  void withoutMasterworkTheUpgradeStaysPlain() {
    craft.ability(AbilitySlot.FIRST, 3, HellforgedSmithing.class);

    assertThat(Forging.isMasterwork(upgrade())).isFalse();
  }

  @Test
  void masterworkNetheriteCanShrugOffFire() {
    HellforgedSmithing smithing = craft.ability(AbilitySlot.FIRST, 3, HellforgedSmithing.class);
    smithing.getConfig().resistPerPieceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("nether", "nether/fire_resist", 1, NetherFireResist.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, Forging.mark(FakeItem.tool("netherite_chestplate", 592), 50));

    EntityDamageEvent burn = craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.FIRE_TICK,
        Id.minecraft("on_fire"), 1D, FinalDamage.IDENTITY));

    assertThat(burn.isCancelled()).isTrue();
  }

  @Test
  void aShrugHissesOnceASecondHowEverOftenTheFireTicks() {
    HellforgedSmithing smithing = craft.ability(AbilitySlot.FIRST, 3, HellforgedSmithing.class);
    smithing.getConfig().resistPerPieceByLevel = new double[]{1D, 1D, 1D};
    craft.learn("nether", "nether/fire_resist", 1, NetherFireResist.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, Forging.mark(FakeItem.tool("netherite_chestplate", 592), 50));

    boolean first = burn().isCancelled();
    boolean second = burn().isCancelled();

    assertThat(first).isTrue();
    assertThat(second).isTrue();
    assertThat(craft.bench.player.heardSounds()).containsOnlyOnce(Id.minecraft("block.fire.extinguish"))
        .doesNotContain(Id.minecraft("block.anvil.hit"));
  }

  private EntityDamageEvent burn() {
    return craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.FIRE_TICK,
        Id.minecraft("on_fire"), 1D, FinalDamage.IDENTITY));
  }

  private ItemRef upgrade() {
    ItemRef result = FakeItem.tool("netherite_pickaxe", 2031);
    return craft.bench.adapt.post(new PrepareResultEvent(craft.bench.player, InventoryKind.SMITHING,
        List.of(FakeItem.of("netherite_upgrade_smithing_template"), FakeItem.tool("diamond_pickaxe", 1561),
            FakeItem.of("netherite_ingot")), result)).result();
  }
}
