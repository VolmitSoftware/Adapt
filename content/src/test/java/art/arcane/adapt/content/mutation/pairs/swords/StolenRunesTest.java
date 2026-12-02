package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Enchanting, first ability: Stolen Runes lends a foe's best enchantment level to your sword. */
class StolenRunesTest {
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillEnchanting.class));
    bench.player.holding(FakeItem.tool("iron_sword", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHitMovesOneLevelAndGivesItBackAfterSixSeconds() {
    learn(1);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);

    bench.advance(121);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isZero();
  }

  @Test
  void theTopLevelKeepsTheLoanForTenSeconds() {
    learn(3);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.advance(121);

    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);
  }

  @Test
  void aSecondHitWhileTheSwordCarriesALoanTakesNothingMore() {
    learn(1);
    TargetingMob zombie = armored();

    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(zombie.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(2);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isEqualTo(1);
  }

  @Test
  void aCreatureInPlainGearLosesNothing() {
    learn(3);
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate"));

    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(bench.player.inventory().mainHand().enchantments()).isEmpty();
  }

  @Test
  void anotherPlayersGearIsNeverLowered() {
    learn(3);
    FakePlayer victim = bench.platform.player("Victim", 1.5D, SignatureBench.Y, 0.5D);
    victim.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate").enchant("protection", 3));

    bench.kit.hit(bench.player, victim, 2D, false);

    assertThat(victim.equipment(EquipmentSlot.CHEST).enchantmentLevel(PROTECTION)).isEqualTo(3);
    assertThat(bench.player.inventory().mainHand().enchantmentLevel(PROTECTION)).isZero();
  }

  private TargetingMob armored() {
    TargetingMob zombie = TargetingMob.monster(bench, 1.5D, 0.5D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.of("diamond_chestplate").enchant("protection", 3));
    return zombie;
  }

  private void learn(int level) {
    bench.ability("swords", "enchanting", AbilitySlot.FIRST, level);
    assertThat(bench.handler("swords", "enchanting", AbilitySlot.FIRST, StolenRunes.class)).isNotNull();
  }
}
