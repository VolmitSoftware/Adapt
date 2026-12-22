package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.crafting.Forging;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Crafting, third ability: Tailored Fit makes your own armor count as none for Glass Cannon. */
class TailoredFitTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;
  private double naked;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillCrafting.class));
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    bench.kit.mutate("unarmed", "crafting");
    bench.upgrade("unarmed", TitanFists.class, 3);
    naked = punch();
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void teach(int level) {
    bench.kit.learn("unarmed", "crafting", AbilitySlot.THIRD, level);
  }

  private double punch() {
    return bench.kit.hit(bench.player, zombie, 1D, false).damage();
  }

  private ItemRef made(String type) {
    ItemRef piece = FakeItem.of(type);
    Forging.stamp(piece, bench.player);
    return piece;
  }

  private void wear(EquipmentSlot slot, ItemRef piece) {
    bench.player.inventory().setArmor(slot, piece);
  }

  @Test
  void armorYouMadeCountsAsNothingForTheFirstTierAtLevelOne() {
    wear(EquipmentSlot.CHEST, FakeItem.of("leather_chestplate"));
    double worn = punch();
    assertThat(worn).isLessThan(naked);

    wear(EquipmentSlot.CHEST, made("leather_chestplate"));
    teach(1);

    assertThat(punch()).isEqualTo(naked);
  }

  @Test
  void aPieceYouDidNotMakeStillCounts() {
    wear(EquipmentSlot.CHEST, FakeItem.of("leather_chestplate"));
    double worn = punch();

    teach(3);

    assertThat(punch()).isEqualTo(worn);
    assertThat(worn).isLessThan(naked);
  }

  @Test
  void aPieceAnotherPlayerMadeDoesNotCount() {
    ItemRef traded = FakeItem.of("leather_chestplate");
    Forging.stamp(traded, bench.platform.player("Smith", 5D, SignatureBench.Y, 5D));
    wear(EquipmentSlot.CHEST, traded);
    double worn = punch();

    teach(3);

    assertThat(punch()).isEqualTo(worn);
  }

  @Test
  void eachLevelOpensHeavierMaterials() {
    wear(EquipmentSlot.CHEST, made("iron_chestplate"));
    double ironWorn = punch();
    teach(1);
    assertThat(punch()).isEqualTo(ironWorn);
    teach(2);
    assertThat(punch()).isEqualTo(naked);

    wear(EquipmentSlot.CHEST, made("diamond_chestplate"));
    assertThat(punch()).isLessThan(naked);
    teach(3);
    assertThat(punch()).isEqualTo(naked);

    wear(EquipmentSlot.CHEST, made("netherite_chestplate"));
    assertThat(punch()).isEqualTo(naked);
  }

  @Test
  void aMixedSetCountsOnlyTheUnmadePiece() {
    wear(EquipmentSlot.HEAD, made("iron_helmet"));
    wear(EquipmentSlot.CHEST, FakeItem.of("iron_chestplate"));
    teach(2);

    double mixed = punch();

    assertThat(mixed).isLessThan(naked);
    wear(EquipmentSlot.CHEST, made("iron_chestplate"));
    assertThat(punch()).isEqualTo(naked);
  }

  @Test
  void aCraftedArmorResultCarriesYourStamp() {
    teach(1);
    PrepareItemCraftEvent prepare = new PrepareItemCraftEvent(bench.player, List.of(), Id.minecraft("iron_chestplate"),
        CraftItemEvent.RecipeKind.SHAPED, false, FakeItem.of("iron_chestplate"));

    bench.adapt.post(prepare);

    assertThat(Forging.craftedBy(prepare.result(), bench.player)).isTrue();
  }
}
