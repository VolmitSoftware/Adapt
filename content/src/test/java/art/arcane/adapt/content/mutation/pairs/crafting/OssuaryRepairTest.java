package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulMarrowArmor;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Crafting leading Trag'oul, second ability: Ossuary Repair mends armor with bones and strengthens Marrow Armor. */
class OssuaryRepairTest {
  @TempDir
  Path data;

  private CraftingBench craft;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void threeBonesMendTwentyFourAtTheFirstLevel() {
    craft.ability(AbilitySlot.SECOND, 1, OssuaryRepair.class);

    assertThat(mend(3).damage()).isEqualTo(76);
  }

  @Test
  void aMendedPieceTakesALittleMoreOffEachHitWithMarrowArmor() {
    craft.ability(AbilitySlot.SECOND, 3, OssuaryRepair.class);
    craft.learn("tragoul", "tragoul/marrow_armor", 1, TragoulMarrowArmor.class);
    craft.bench.player.inventory().setArmor(EquipmentSlot.CHEST, mend(1));

    EntityDamageEvent hit = craft.bench.adapt.post(new EntityDamageEvent(craft.bench.player, DamageCause.MAGIC,
        Id.minecraft("magic"), 1D, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isCloseTo(1D - (0.15D * 0.25D), within(1.0E-9D));
  }

  @Test
  void anUndamagedPieceShowsNoResult() {
    craft.ability(AbilitySlot.SECOND, 3, OssuaryRepair.class);

    ItemRef result = craft.prepare(FakeItem.tool("iron_chestplate", 240), Id.adapt(OssuaryRepair.RECIPE_PREFIX + "1"),
        FakeItem.tool("iron_chestplate", 240), CraftingBench.item("bone")).result();

    assertThat(result.isEmpty()).isTrue();
  }

  private ItemRef mend(int bones) {
    ItemRef piece = FakeItem.tool("iron_chestplate", 240);
    piece.setDamage(100);
    ItemRef[] grid = new ItemRef[bones + 1];
    grid[0] = piece;
    for (int bone = 1; bone <= bones; bone++) {
      grid[bone] = CraftingBench.item("bone");
    }
    return craft.prepare(FakeItem.tool("iron_chestplate", 240), Id.adapt(OssuaryRepair.RECIPE_PREFIX + bones), grid).result();
  }
}
