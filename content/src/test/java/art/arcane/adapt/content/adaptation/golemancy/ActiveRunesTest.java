package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneEffects;
import art.arcane.adapt.content.golem.GolemRuneType;
import art.arcane.adapt.content.golem.GolemStat;
import art.arcane.adapt.content.golem.GolemStatDelta;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

class ActiveRunesTest {
  private static final double FALLOFF = 0.5D;
  private static final List<Double> SPEED = List.of(0.10D, 0.20D, 0.30D);

  @Test
  void eachFurtherCopyCountsTheFalloffTimesTheOneBefore() {
    ActiveRunes three = runes(rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 3));

    assertThat(three.weight(0)).isEqualTo(1D);
    assertThat(three.weight(1)).isEqualTo(0.5D);
    assertThat(three.weight(2)).isEqualTo(0.25D);
    assertThat(three.copies(GolemRuneType.SWIFTNESS)).isEqualTo(3);
    assertThat(three.value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.3D + 0.15D + 0.075D, offset(1e-9));
  }

  @Test
  void theStrongestTierCountsInFullWhateverTheSlotOrder() {
    double weakFirst = runes(rune(GolemRuneType.SWIFTNESS, 1), rune(GolemRuneType.SWIFTNESS, 3)).value(SPEED, GolemRuneType.SWIFTNESS);
    double strongFirst = runes(rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 1)).value(SPEED, GolemRuneType.SWIFTNESS);

    assertThat(weakFirst).isCloseTo(0.3D + 0.05D, offset(1e-9));
    assertThat(strongFirst).isEqualTo(weakFirst);
    assertThat(runes(rune(GolemRuneType.SWIFTNESS, 1), rune(GolemRuneType.SWIFTNESS, 3)).stacks())
        .containsExactlyEntriesOf(Map.of(GolemRuneType.SWIFTNESS, List.of(3, 1)));
  }

  @Test
  void mixedTiersSortStrongestFirstAndOtherAspectsStayApart() {
    ActiveRunes mixed = runes(rune(GolemRuneType.SWIFTNESS, 2), rune(GolemRuneType.MIGHT, 1), rune(GolemRuneType.SWIFTNESS, 3),
        rune(GolemRuneType.SWIFTNESS, 1));

    assertThat(mixed.value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.3D + 0.1D + 0.025D, offset(1e-9));
    assertThat(mixed.value(List.of(2D, 4D, 6D), GolemRuneType.MIGHT)).isEqualTo(2D);
    assertThat(mixed.copies(GolemRuneType.TIDE)).isZero();
  }

  @Test
  void aRunesRankIsItsPlaceInTheStrongestFirstOrder() {
    List<GolemRune> active = List.of(rune(GolemRuneType.TIDE, 1), rune(GolemRuneType.TIDE, 3), rune(GolemRuneType.MIGHT, 1),
        rune(GolemRuneType.TIDE, 3));

    assertThat(ActiveRunes.rank(active, 1)).isZero();
    assertThat(ActiveRunes.rank(active, 3)).isEqualTo(1);
    assertThat(ActiveRunes.rank(active, 0)).isEqualTo(2);
    assertThat(ActiveRunes.rank(active, 2)).isZero();
  }

  @Test
  void tierUpScalesEveryCopyBeforeTheFalloff() {
    ActiveRunes boosted = new ActiveRunes(List.of(rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 1)), true, 0.25D, FALLOFF);

    assertThat(boosted.value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.375D + 0.1D, offset(1e-9));
  }

  @Test
  void chancesAndCutsCombineAsIndependentRollsAndNeverReachCertainty() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    ActiveRunes three = runes(rune(GolemRuneType.ENTROPY, 3), rune(GolemRuneType.ENTROPY, 3), rune(GolemRuneType.ENTROPY, 3),
        rune(GolemRuneType.ORDER, 3), rune(GolemRuneType.ORDER, 3), rune(GolemRuneType.ORDER, 3),
        rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 3));

    GolemRuneEffects effects = GolemRunicAugments.runeEffects(config, three);

    assertThat(effects.bonusYield()).isCloseTo(1D - 0.85D * 0.925D * 0.9625D, offset(1e-9));
    assertThat(effects.reclaimDelayMultiplier()).isCloseTo(0.25D * 0.625D * 0.8125D, offset(1e-9)).isPositive();
    assertThat(GolemRunicAugments.runeWorkInterval(config, three)).isCloseTo(0.7D * 0.85D * 0.925D, offset(1e-9));
    assertThat(runes(rune(GolemRuneType.ENTROPY, 3)).chance(config.entropyBonusYieldByTier, GolemRuneType.ENTROPY)).isCloseTo(0.15D, offset(1e-9));
  }

  @Test
  void cappedEffectsStayAtTheirCaps() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    config.orderChannelsByTier = List.of(10, 10, 10);
    ActiveRunes stacked = new ActiveRunes(List.of(rune(GolemRuneType.BULWARK, 3), rune(GolemRuneType.BULWARK, 3), rune(GolemRuneType.BULWARK, 3),
        rune(GolemRuneType.TIDE, 3), rune(GolemRuneType.TIDE, 3), rune(GolemRuneType.ORDER, 3), rune(GolemRuneType.ORDER, 3)), true, 0.25D, FALLOFF);

    assertThat(GolemRunicAugments.runeStats(config, stacked))
        .contains(GolemStatDelta.add(GolemStat.KNOCKBACK_RESISTANCE, 1D), GolemStatDelta.add(GolemStat.WATER_MOVEMENT_EFFICIENCY, 1D));
    assertThat(GolemRunicAugments.runeEffects(config, stacked).channelSlots()).isEqualTo(16);
  }

  @Test
  void weaknessLevelComesFromTheStrongestCopyWhileItsDurationStacks() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    ActiveRunes entropy = runes(rune(GolemRuneType.ENTROPY, 3), rune(GolemRuneType.ENTROPY, 3), rune(GolemRuneType.ENTROPY, 2));

    assertThat(entropy.strongest(config.entropyWeaknessLevelByTier, GolemRuneType.ENTROPY)).isEqualTo(2);
    assertThat(entropy.count(config.entropyWeaknessSecondsByTier, GolemRuneType.ENTROPY)).isEqualTo(5);
    assertThat(runes(rune(GolemRuneType.EMBER, 3), rune(GolemRuneType.EMBER, 3)).count(config.emberIgniteSecondsByTier, GolemRuneType.EMBER))
        .isEqualTo(9);
  }

  @Test
  void wardsHoldWhileAnyCopyGrantsThemAndExtraCopiesAddNothing() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();

    assertThat(runes(rune(GolemRuneType.EMBER, 1), rune(GolemRuneType.EMBER, 2)).flag(config.emberFireImmuneByTier, GolemRuneType.EMBER)).isTrue();
    assertThat(runes(rune(GolemRuneType.EMBER, 1), rune(GolemRuneType.EMBER, 1)).flag(config.emberFireImmuneByTier, GolemRuneType.EMBER)).isFalse();
  }

  @Test
  void aZeroFalloffMakesExtraCopiesInertAndTheFalloffIsClamped() {
    ActiveRunes inert = new ActiveRunes(List.of(rune(GolemRuneType.MIGHT, 3), rune(GolemRuneType.MIGHT, 3)), false, 0D, 0D);
    ActiveRunes full = new ActiveRunes(List.of(rune(GolemRuneType.MIGHT, 3), rune(GolemRuneType.MIGHT, 3)), false, 0D, 4D);

    assertThat(inert.value(List.of(2D, 4D, 6D), GolemRuneType.MIGHT)).isEqualTo(6D);
    assertThat(full.falloff()).isEqualTo(1D);
    assertThat(full.value(List.of(2D, 4D, 6D), GolemRuneType.MIGHT)).isEqualTo(12D);
    assertThat(new ActiveRunes(List.of(), false, 0D, Double.NaN).falloff()).isZero();
  }

  @Test
  void addingACopyRestacksTheAspect() {
    ActiveRunes one = runes(rune(GolemRuneType.SWIFTNESS, 1));

    ActiveRunes two = one.with(rune(GolemRuneType.SWIFTNESS, 3));

    assertThat(two.stacks()).containsExactlyEntriesOf(Map.of(GolemRuneType.SWIFTNESS, List.of(3, 1)));
    assertThat(one.copies(GolemRuneType.SWIFTNESS)).isEqualTo(1);
  }

  @Test
  void fullStacksCountEveryCopyInFullExceptEntropy() {
    List<GolemRune> active = List.of(rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.SWIFTNESS, 3), rune(GolemRuneType.ENTROPY, 3),
        rune(GolemRuneType.ENTROPY, 3));
    ActiveRunes full = new ActiveRunes(active, false, 0D, FALLOFF, true);

    assertThat(full.value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.6D, offset(1e-9));
    assertThat(full.value(SPEED, GolemRuneType.ENTROPY)).isCloseTo(0.45D, offset(1e-9));
    assertThat(full.with(rune(GolemRuneType.SWIFTNESS, 3)).value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.9D, offset(1e-9));
    assertThat(new ActiveRunes(active, false, 0D, FALLOFF).value(SPEED, GolemRuneType.SWIFTNESS)).isCloseTo(0.45D, offset(1e-9));
  }

  private static ActiveRunes runes(GolemRune... runes) {
    return new ActiveRunes(List.of(runes), false, 0D, FALLOFF);
  }

  private static GolemRune rune(GolemRuneType aspect, int tier) {
    return new GolemRune(aspect, tier);
  }
}
