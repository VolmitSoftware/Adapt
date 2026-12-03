package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Enchanting, first ability: Lifted Enchant takes a mob's best enchantment onto a book. */
class LiftedEnchantTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id PROTECTION = Id.minecraft("protection");

  @Test
  void anUnseenHitLiftsTheEnchantmentOneLevelLowerAtTheFirstLevel() {
    bench.ability("stealth", "enchanting", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "enchanting", AbilitySlot.FIRST, LiftedEnchant.class)).isNotNull();
    PairTests.unseen(bench);
    StealthPairMob mob = armored();

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isZero();
    assertThat(book().storedEnchantments()).containsEntry(PROTECTION, 2);
  }

  @Test
  void theSecondLevelLiftsItWhole() {
    bench.ability("stealth", "enchanting", AbilitySlot.FIRST, 2);
    PairTests.unseen(bench);

    bench.kit.hit(bench.player, armored(), 1D, false);

    assertThat(book().storedEnchantments()).containsEntry(PROTECTION, 3);
  }

  @Test
  void aSeenHitLiftsNothing() {
    bench.ability("stealth", "enchanting", AbilitySlot.FIRST, 3);
    StealthPairMob mob = armored();

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
  }

  @Test
  void gearTheMobPickedUpIsLeftAlone() {
    bench.ability("stealth", "enchanting", AbilitySlot.FIRST, 3);
    PairTests.unseen(bench);
    StealthPairMob mob = armored();
    mob.setEquipmentDropChance(EquipmentSlot.CHEST, 2F);

    bench.kit.hit(bench.player, mob, 1D, false);

    assertThat(mob.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(bench.count(Id.minecraft("enchanted_book"))).isZero();
  }

  private StealthPairMob armored() {
    StealthPairMob mob = PairTests.mob(bench);
    ItemRef chest = bench.platform.host().items().create(Id.minecraft("iron_chestplate"));
    chest.setEnchantment(PROTECTION, 3);
    mob.setEquipment(EquipmentSlot.CHEST, chest);
    return mob;
  }

  private ItemRef book() {
    return bench.player.inventory().contents().stream()
        .filter(item -> item != null && Id.minecraft("enchanted_book").equals(item.type())).findFirst().orElseThrow();
  }
}
