package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class CombatMathTest {
  private static final double DAMAGE = 10D;

  private final FakeWorld world = new FakeWorld("world");

  @Test
  void vanillaArmorFormula() {
    assertThat(CombatMath.armorReduced(10D, 0D, 0D)).isEqualTo(10D);
    assertThat(CombatMath.armorReduced(10D, 20D, 0D)).isCloseTo(10D * (1D - (15D / 25D)), within(1.0E-9D));
    assertThat(CombatMath.armorReduced(10D, 20D, 12D)).isCloseTo(10D * (1D - (18D / 25D)), within(1.0E-9D));
    assertThat(CombatMath.armorReduced(100D, 20D, 0D)).isCloseTo(100D * (1D - (4D / 25D)), within(1.0E-9D));
  }

  @Test
  void shareZeroChangesNothing() {
    EntityDamageEvent e = hit(armored(20D, 8D));

    CombatMath.pierce(e, 0D);

    assertThat(e.damage()).isEqualTo(DAMAGE);
  }

  @Test
  void shareOneLandsAsTheUnarmoredHit() {
    EntityDamageEvent e = hit(armored(20D, 0D));

    CombatMath.pierce(e, 1D);

    assertThat(CombatMath.armorReduced(e.damage(), 20D, 0D)).isCloseTo(DAMAGE, within(1.0E-6D));
  }

  @Test
  void netheriteToughnessHalfShare() {
    double reduced = CombatMath.armorReduced(DAMAGE, 20D, 12D);
    EntityDamageEvent e = hit(armored(20D, 12D));

    CombatMath.pierce(e, 0.5D);

    assertThat(e.damage()).isGreaterThan(DAMAGE);
    assertThat(CombatMath.armorReduced(e.damage(), 20D, 12D)).isCloseTo((DAMAGE + reduced) * 0.5D, within(1.0E-6D));
  }

  @Test
  void anUnarmoredTargetIsLeftAlone() {
    EntityDamageEvent e = hit(armored(0D, 0D));

    CombatMath.pierce(e, 1D);

    assertThat(e.damage()).isEqualTo(DAMAGE);
  }

  private FakeLiving armored(double armor, double toughness) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(world, 1D, 64D, 0D));
    zombie.setAttributeBase(Attributes.ARMOR, armor);
    zombie.setAttributeBase(Attributes.ARMOR_TOUGHNESS, toughness);
    return zombie;
  }

  private static EntityDamageEvent hit(FakeLiving victim) {
    return new EntityDamageEvent(victim, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), DAMAGE,
        FinalDamage.IDENTITY);
  }
}
