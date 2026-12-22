package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GolemRuneEffectsTest {
  @Test
  void noRunesMeanNoBonusesAndOneChannel() {
    GolemRuneEffects none = GolemRuneEffects.NONE;

    assertThat(none.radiusBonus()).isZero();
    assertThat(none.channelSlots()).isEqualTo(1);
    assertThat(none.reclaimDelayMultiplier()).isEqualTo(1D);
    assertThat(none.bonusYield(GolemCoreType.HARVESTER)).isZero();
  }

  @Test
  void valuesAreClampedToWhatTheyCanMean() {
    GolemRuneEffects wild = new GolemRuneEffects(-4D, 40, 3D, 2D);
    GolemRuneEffects broken = new GolemRuneEffects(Double.NaN, -1, Double.NaN, Double.POSITIVE_INFINITY);

    assertThat(wild.radiusBonus()).isZero();
    assertThat(wild.channelSlots()).isEqualTo(16);
    assertThat(wild.reclaimDelayMultiplier()).isEqualTo(1D);
    assertThat(wild.bonusYield()).isEqualTo(1D);
    assertThat(broken.radiusBonus()).isZero();
    assertThat(broken.channelSlots()).isEqualTo(1);
    assertThat(broken.reclaimDelayMultiplier()).isEqualTo(1D);
    assertThat(broken.bonusYield()).isZero();
  }

  @Test
  void theChannelMaskKeepsOnlyAsManyChannelsAsTheGolemHasSlots() {
    int mask = ChannelMask.of(DyeColor.WHITE, DyeColor.LIME, DyeColor.RED);

    assertThat(GolemRuneEffects.NONE.channels(mask)).isEqualTo(ChannelMask.of(DyeColor.WHITE));
    assertThat(new GolemRuneEffects(0D, 1, 1D, 0D).channels(mask)).isEqualTo(ChannelMask.of(DyeColor.WHITE, DyeColor.LIME));
    assertThat(new GolemRuneEffects(0D, 3, 1D, 0D).channels(mask)).isEqualTo(mask);
    assertThat(GolemRuneEffects.NONE.channels(ChannelMask.NONE)).isEqualTo(ChannelMask.NONE);
  }

  @Test
  void bonusYieldAppliesOnlyToHarvestingCores() {
    GolemRuneEffects entropy = new GolemRuneEffects(0D, 0, 1D, 0.1D);

    assertThat(entropy.bonusYield(GolemCoreType.HARVESTER)).isEqualTo(0.1D);
    assertThat(entropy.bonusYield(GolemCoreType.LUMBER)).isEqualTo(0.1D);
    assertThat(entropy.bonusYield(GolemCoreType.BREAKER)).isEqualTo(0.1D);
    assertThat(entropy.bonusYield(GolemCoreType.ANGLER)).isEqualTo(0.1D);
    assertThat(entropy.bonusYield(GolemCoreType.GATHERER)).isZero();
    assertThat(entropy.bonusYield(GolemCoreType.GUARDIAN)).isZero();
  }

  @Test
  void eachDropThatWinsItsRollIsYieldedTwice() {
    ItemRef wheat = mock(ItemRef.class);
    ItemRef seeds = mock(ItemRef.class);
    ItemRef extraSeeds = mock(ItemRef.class);
    when(seeds.copy()).thenReturn(extraSeeds);
    Deque<Double> rolls = new ArrayDeque<>(List.of(0.5D, 0.05D));
    GolemRuneEffects entropy = new GolemRuneEffects(0D, 0, 1D, 0.1D);

    List<ItemRef> drops = entropy.withBonusYield(GolemCoreType.HARVESTER, List.of(wheat, seeds), rolls::pop);

    assertThat(drops).containsExactly(wheat, seeds, extraSeeds);
    verify(wheat, never()).copy();
  }

  @Test
  void coresWithoutBonusYieldKeepTheirDropsUntouched() {
    ItemRef wheat = mock(ItemRef.class);
    GolemRuneEffects entropy = new GolemRuneEffects(0D, 0, 1D, 0.1D);

    assertThat(entropy.withBonusYield(GolemCoreType.GATHERER, List.of(wheat), () -> 0D)).containsExactly(wheat);
    assertThat(GolemRuneEffects.NONE.withBonusYield(GolemCoreType.HARVESTER, List.of(wheat), () -> 0D)).containsExactly(wheat);
    verify(wheat, never()).copy();
  }

  @Test
  void aTieredUpRuneUsesTheNextTierAndATierThreeRuneGainsTheBoost() {
    assertThat(GolemRuneEffects.effectiveTier(1, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(2, 1D));
    assertThat(GolemRuneEffects.effectiveTier(2, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(3, 1D));
    assertThat(GolemRuneEffects.effectiveTier(3, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(3, 1.25D));
  }

  @Test
  void withoutTierUpEveryRuneKeepsItsSlottedTierAndAMissingRuneStaysAtZero() {
    for (int tier = GolemRuneType.MIN_TIER; tier < GolemRuneType.MAX_TIER; tier++) {
      assertThat(GolemRuneEffects.effectiveTier(tier, false, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(tier, 1D));
    }
    assertThat(GolemRuneEffects.effectiveTier(0, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(0, 1D));
  }

  @Test
  void aTierFourRuneReadsTierThreeTimesOnePointFiveAndEntropyOnePointTwoFive() {
    assertThat(GolemRuneEffects.effectiveTier(4, false, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(4, 1.5D));
    assertThat(GolemRuneEffects.effectiveTier(GolemRuneType.MIGHT, 4, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(4, 1.5D));
    assertThat(GolemRuneEffects.effectiveTier(GolemRuneType.ENTROPY, 4, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(4, 1.25D));
    assertThat(GolemRuneEffects.effectiveTier(GolemRuneType.MIGHT, 3, true, 0.25D)).isEqualTo(new GolemRuneEffects.Tier(3, 1.25D));
    assertThat(GolemRuneType.isTier(4)).isTrue();
    assertThat(GolemRuneType.isTier(5)).isFalse();
  }

  @Test
  void aNegativeOrBrokenBoostNeverWeakensATierThreeRune() {
    assertThat(GolemRuneEffects.effectiveTier(3, true, -0.5D)).isEqualTo(new GolemRuneEffects.Tier(3, 1D));
    assertThat(GolemRuneEffects.effectiveTier(3, true, Double.NaN)).isEqualTo(new GolemRuneEffects.Tier(3, 1D));
  }

  @Test
  void anEffectiveTierScalesNumbersAndRoundsWholeValues() {
    GolemRuneEffects.Tier boosted = new GolemRuneEffects.Tier(3, 1.25D);

    assertThat(boosted.scale(6D)).isEqualTo(7.5D);
    assertThat(boosted.scale(3)).isEqualTo(4);
    assertThat(boosted.scale(2)).isEqualTo(3);
    assertThat(new GolemRuneEffects.Tier(2, 1D).scale(4)).isEqualTo(4);
    assertThat(new GolemRuneEffects.Tier(2, 1D).scale(0.2D)).isEqualTo(0.2D);
  }

  @Test
  void aHugeMultiplierSaturatesWholeValuesInsteadOfOverflowing() {
    GolemRuneEffects.Tier huge = new GolemRuneEffects.Tier(3, 1e12D);

    assertThat(huge.scale(Integer.MAX_VALUE)).isEqualTo(Integer.MAX_VALUE);
    assertThat(huge.scale(-5)).isEqualTo(Integer.MIN_VALUE);
    assertThat(huge.scale(3)).isEqualTo(Integer.MAX_VALUE);
  }

  @Test
  void enchantedTreasureIsNeverCopied() {
    ItemRef book = mock(ItemRef.class);
    ItemRef bow = mock(ItemRef.class);
    ItemRef cod = mock(ItemRef.class);
    ItemRef extraCod = mock(ItemRef.class);
    when(book.storedEnchantments()).thenReturn(Map.of(Id.minecraft("mending"), 1));
    when(bow.enchantments()).thenReturn(Map.of(Id.minecraft("power"), 4));
    when(cod.copy()).thenReturn(extraCod);
    GolemRuneEffects entropy = new GolemRuneEffects(0D, 0, 1D, 1D);

    List<ItemRef> drops = entropy.withBonusYield(GolemCoreType.ANGLER, List.of(book, bow, cod), () -> 0D);

    assertThat(drops).containsExactly(book, bow, cod, extraCod);
    verify(book, never()).copy();
    verify(bow, never()).copy();
  }
}
