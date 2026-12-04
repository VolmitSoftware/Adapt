package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GolemRunicAugmentsLatticeTest {
  private static final GolemRunicAugments.Config DEFAULTS = new GolemRunicAugments.Config();

  @Test
  void theLatticeUsesTheRunicAugmentsValuesForEachTier() {
    GolemRunicAugments.Lattice lattice = GolemRunicAugments.lattice(DEFAULTS,
        List.of(rune(GolemRuneType.SWIFTNESS, 1), rune(GolemRuneType.MIGHT, 2), rune(GolemRuneType.BULWARK, 3), rune(GolemRuneType.EMBER, 2)), false);

    assertThat(lattice.stats()).containsExactlyInAnyOrder(
        GolemStatDelta.multiplyBase(GolemStat.MOVEMENT_SPEED, 0.10D),
        GolemStatDelta.add(GolemStat.ATTACK_DAMAGE, 4.0D),
        GolemStatDelta.add(GolemStat.ARMOR, 12.0D),
        GolemStatDelta.add(GolemStat.ARMOR_TOUGHNESS, 4.0D),
        GolemStatDelta.add(GolemStat.KNOCKBACK_RESISTANCE, 0.5D));
    assertThat(lattice.igniteTicks()).isEqualTo(80);
    assertThat(lattice.fireImmune()).isTrue();
  }

  @Test
  void aTierOneEmberIgnitesWithoutFireImmunity() {
    GolemRunicAugments.Lattice lattice = GolemRunicAugments.lattice(DEFAULTS, List.of(rune(GolemRuneType.EMBER, 1)), false);

    assertThat(lattice.stats()).isEmpty();
    assertThat(lattice.igniteTicks()).isEqualTo(40);
    assertThat(lattice.fireImmune()).isFalse();
  }

  @Test
  void aLatticeStacksRunesOfOneAspectWithTheFalloff() {
    GolemRunicAugments.Lattice lattice = GolemRunicAugments.lattice(DEFAULTS,
        List.of(rune(GolemRuneType.MIGHT, 2), rune(GolemRuneType.MIGHT, 2), rune(GolemRuneType.EMBER, 1), rune(GolemRuneType.EMBER, 2)), false);

    assertThat(lattice.stats()).containsExactly(GolemStatDelta.add(GolemStat.ATTACK_DAMAGE, 6.0D));
    assertThat(lattice.igniteTicks()).isEqualTo(100);
    assertThat(lattice.fireImmune()).isTrue();
  }

  @Test
  void onlyAMasterworkLatticeWeakensWithEntropy() {
    List<GolemRune> entropy = List.of(rune(GolemRuneType.ENTROPY, 3));

    GolemRunicAugments.Lattice masterwork = GolemRunicAugments.lattice(DEFAULTS, entropy, true);
    GolemRunicAugments.Lattice plain = GolemRunicAugments.lattice(DEFAULTS, entropy, false);

    assertThat(masterwork.weaknessTicks()).isPositive();
    assertThat(masterwork.weaknessAmplifier()).isNotNegative();
    assertThat(plain.weaknessTicks()).isZero();
  }

  @Test
  void anEmptyLatticeDoesNothing() {
    GolemRunicAugments.Lattice lattice = GolemRunicAugments.lattice(DEFAULTS, List.of(), false);

    assertThat(lattice.stats()).isEmpty();
    assertThat(lattice.igniteTicks()).isZero();
    assertThat(lattice.fireImmune()).isFalse();
  }

  @Test
  void theMaxTierFollowsTheRunicAugmentsLevel() {
    assertThat(GolemRunicAugments.maxTier(DEFAULTS, 0)).isZero();
    assertThat(GolemRunicAugments.maxTier(DEFAULTS, 1)).isEqualTo(1);
    assertThat(GolemRunicAugments.maxTier(DEFAULTS, 3)).isEqualTo(2);
    assertThat(GolemRunicAugments.maxTier(DEFAULTS, 5)).isEqualTo(3);
  }

  private static GolemRune rune(GolemRuneType aspect, int tier) {
    return new GolemRune(aspect, tier);
  }
}
