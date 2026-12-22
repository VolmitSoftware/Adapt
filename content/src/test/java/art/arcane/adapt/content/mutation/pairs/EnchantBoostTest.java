package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class EnchantBoostTest {
  private final FakeWorld world = new FakeWorld("enchant");
  private final Loc at = new Loc(world, 0, 64, 0);

  @Test
  void sharpnessFivePlusTwoLevelsDealsSevenLevelsOfSharpness() {
    FakeItem sword = FakeItem.of("diamond_sword").enchant("sharpness", 5);
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), at);

    int level = EnchantBoost.virtualLevel(sword, EnchantBoost.SHARPNESS, 2, 10);
    double bonus = EnchantBoost.damageBonus(Map.of(EnchantBoost.SHARPNESS, level), cow, null, false);

    assertThat(level).isEqualTo(7);
    assertThat(bonus).isCloseTo(4.0D, within(1.0E-9));
    assertThat(EnchantBoost.virtualLevel(sword, EnchantBoost.SHARPNESS, 2, 6)).isEqualTo(6);
    assertThat(EnchantBoost.virtualLevel(sword, EnchantBoost.SMITE, 2, 10)).isZero();
    assertThat(EnchantBoost.virtualLevel(sword, EnchantBoost.SHARPNESS, EnchantBoost.PLAYER_EXTRA_CAP, 10)).isEqualTo(5);
  }

  @Test
  void smiteCountsOnlyOnUndead() {
    Map<Id, Integer> levels = Map.of(EnchantBoost.SMITE, 4);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), at);
    zombie.trait(EntityTrait.UNDEAD);
    FakeLiving cow = new FakeLiving(Id.minecraft("cow"), at);

    assertThat(EnchantBoost.damageBonus(levels, zombie, null, false)).isCloseTo(10.0D, within(1.0E-9));
    assertThat(EnchantBoost.damageBonus(levels, cow, null, false)).isZero();
  }

  @Test
  void aPlayerTargetTakesOnlyTheHighestEnchantment() {
    Map<Id, Integer> levels = Map.of(EnchantBoost.SHARPNESS, 3, EnchantBoost.IMPALING, 2);
    FakePlayer swimmer = new FakePlayer("Swimmer", at);
    swimmer.setInWater(true);

    assertThat(EnchantBoost.damageBonus(levels, swimmer, null, true)).isCloseTo(5.0D, within(1.0E-9));
    assertThat(EnchantBoost.damageBonus(levels, swimmer, null, false)).isCloseTo(7.0D, within(1.0E-9));
    FakeItem trident = FakeItem.of("trident").enchant("sharpness", 3).enchant("impaling", 2);
    assertThat(EnchantBoost.damageBonus(trident, swimmer)).isCloseTo(5.0D, within(1.0E-9));
  }

  @Test
  void powerAddsAQuarterOfTheArrowDamagePerLevel() {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), at);
    arrow.setDamage(2.0D);

    double bonus = EnchantBoost.damageBonus(Map.of(EnchantBoost.POWER, 4), new FakeLiving(Id.minecraft("cow"), at), arrow, false);

    assertThat(bonus).isCloseTo(2.0D, within(1.0E-9));
  }

  @Test
  void virtualLevelsLeaveOutLootRepairAndCursesAndTakeTheBooksHigherLevels() {
    FakeItem sword = FakeItem.of("iron_sword").enchant("sharpness", 2).enchant("looting", 3).enchant("mending", 1)
        .enchant("vanishing_curse", 1);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(EnchantBoost.SHARPNESS, 4);
    book.setStoredEnchantment(EnchantBoost.SMITE, 1);

    Map<Id, Integer> levels = EnchantBoost.virtualLevels(sword, 1, 5, book);

    assertThat(levels).containsOnly(Map.entry(EnchantBoost.SHARPNESS, 5), Map.entry(EnchantBoost.SMITE, 2));
  }

  @Test
  void protectionScaleIsCappedAtTwentyEpfAndAtTheExtraLimit() {
    FakePlayer wearer = new FakePlayer("Knight", at);
    for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
      wearer.setEquipment(slot, FakeItem.of("iron_helmet").enchant("protection", 4));
    }
    EntityDamageEvent hit = new EntityDamageEvent(wearer, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10.0D,
        FinalDamage.IDENTITY);

    double scale = EnchantBoost.protectionScale(wearer, Map.of(EnchantBoost.PROTECTION, 10), hit, 2);

    assertThat(scale).isCloseTo((1.0D - 18 * 0.04D) / (1.0D - 16 * 0.04D), within(1.0E-9));
    assertThat(EnchantBoost.protectionScale(wearer, Map.of(EnchantBoost.PROTECTION, 10), hit, 10))
        .isCloseTo((1.0D - 20 * 0.04D) / (1.0D - 16 * 0.04D), within(1.0E-9));
    assertThat(EnchantBoost.protectionScale(wearer, Map.of(EnchantBoost.FIRE_PROTECTION, 4), hit, 10)).isEqualTo(1.0D);
    EntityDamageEvent fall = new EntityDamageEvent(wearer, DamageCause.VOID, Id.minecraft("out_of_world"), 10.0D,
        FinalDamage.IDENTITY);
    assertThat(EnchantBoost.protectionScale(wearer, Map.of(EnchantBoost.PROTECTION, 2), fall, 2)).isEqualTo(1.0D);
  }

  @Test
  void densityAndBreachFollowVanillaRates() {
    assertThat(EnchantBoost.densityBonus(3, 4.0D)).isCloseTo(6.0D, within(1.0E-9));
    assertThat(EnchantBoost.densityBonus(0, 4.0D)).isZero();
    assertThat(EnchantBoost.breachShare(4)).isCloseTo(0.6D, within(1.0E-9));
    assertThat(EnchantBoost.breachShare(9)).isEqualTo(1.0D);
  }
}
