package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.golem.GolemMastery;
import art.arcane.adapt.content.golem.GolemRune;
import art.arcane.adapt.content.golem.GolemRuneLayout;
import art.arcane.adapt.content.golem.GolemRuneType;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RuneLoreTest extends AdaptTestBase {
  @Test
  void configuredReachUsesTheSameMasterworkStrengthAsRuntime() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    config.tideRadiusByTier = List.of(3D, 7D, 11D);
    List<String> lore = RuneLore.describe(config, new GolemRune(GolemRuneType.TIDE, 3), new GolemMastery.Perks(0, false, true, 0.25D));

    assertThat(lore).contains("Work and mob detection reach: +13.75 blocks", "Masterwork: tier 3 numeric effects, strength ×1.25");
  }

  @Test
  void numericTierBoostDoesNotPromiseWardsFromUnboostedFlagTables() {
    List<String> lore = RuneLore.describe(new GolemRunicAugments.Config(), new GolemRune(GolemRuneType.EMBER, 1),
        new GolemMastery.Perks(0, false, true, 0.25D));

    assertThat(lore).contains("Attacks ignite targets for 4 seconds");
    assertThat(lore).doesNotContain("Immune to fire damage", "Immune to lava damage");
  }

  @Test
  void boundedEffectsShowActualClampedValues() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    config.orderChannelsByTier = List.of(40, 40, 40);
    config.orderReclaimDelayByTier = List.of(2D, 2D, 2D);
    List<String> lore = RuneLore.describe(config, new GolemRune(GolemRuneType.ORDER, 1), GolemMastery.Perks.NONE);

    assertThat(lore).containsExactly("Select up to 16 channels", "Failed-job retry delay: 100% shorter");
  }

  @Test
  void aStackedRuneShowsItsShareTheAspectTotalAndWhatTheNextCopyAdds() {
    List<GolemRune> active = List.of(new GolemRune(GolemRuneType.SWIFTNESS, 3), new GolemRune(GolemRuneType.SWIFTNESS, 3),
        new GolemRune(GolemRuneType.SWIFTNESS, 3));

    List<String> lore = RuneLore.stack(new GolemRunicAugments.Config(), active, 1, GolemMastery.Perks.NONE);

    assertThat(lore).containsExactly(
        "Strength: 50%",
        TextFormat.LIGHT_PURPLE + "Swiftness ×3",
        "Movement speed: +52.5%",
        "Workers: 44.96% shorter action delays",
        TextFormat.LIGHT_PURPLE + "Next tier 3 rune",
        "Movement speed: +52.5 → 56.25%",
        "Workers: 44.96 → 47.03% shorter action delays");
  }

  @Test
  void aLoneRuneShowsItsOwnNumbersAndWhatASecondCopyAdds() {
    List<String> lore = RuneLore.stack(new GolemRunicAugments.Config(), List.of(new GolemRune(GolemRuneType.MIGHT, 2)), 0, GolemMastery.Perks.NONE);

    assertThat(lore).containsExactly(
        "Workers: +100% carry capacity",
        "Melee attackers: +4 damage",
        TextFormat.LIGHT_PURPLE + "Next tier 2 rune",
        "Workers: +100 → 150% carry capacity",
        "Melee attackers: +4 → 6 damage");
  }

  @Test
  void theNextCopyLeavesOutWardsAndCapsItCannotRaise() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    List<String> ember = RuneLore.stack(config, List.of(new GolemRune(GolemRuneType.EMBER, 3)), 0, GolemMastery.Perks.NONE);
    config.stackFalloff = 0D;
    List<String> inert = RuneLore.stack(config, List.of(new GolemRune(GolemRuneType.BULWARK, 3)), 0, GolemMastery.Perks.NONE);

    assertThat(ember).containsExactly("Attacks ignite targets for 6 seconds", "Immune to fire damage", "Immune to lava damage",
        TextFormat.LIGHT_PURPLE + "Next tier 3 rune", "Attacks ignite targets for 6 → 9 seconds");
    assertThat(inert).containsExactly("Armor: +12", "Armor toughness: +4", "Knockback resistance: +50%");
  }

  @Test
  void slottedRunesOutsideTheWorkingStackAreLeftOut() {
    GolemRuneLayout layout = new GolemRuneLayout(2, List.of(1, 1, 3), 3, List.of(1, 1, 1), Set.of());
    List<GolemRune> runes = List.of(new GolemRune(GolemRuneType.MIGHT, 1), new GolemRune(GolemRuneType.MIGHT, 1), new GolemRune(GolemRuneType.MIGHT, 1));
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();

    assertThat(RuneLore.slotted(config, runes, layout, 1, GolemMastery.Perks.NONE)).startsWith("Strength: 50%", TextFormat.LIGHT_PURPLE + "Might ×2");
    assertThat(RuneLore.slotted(config, runes, layout, 2, GolemMastery.Perks.NONE)).isEmpty();
  }

  @Test
  void everyPurchasedRunicRankAddsSlotsOrTierAccess() {
    GolemRunicAugments.Config config = new GolemRunicAugments.Config();
    for (int rank = 1; rank < config.maxTierByLevel.size(); rank++) {
      boolean moreSlots = config.extraSlotsByLevel.get(rank) > config.extraSlotsByLevel.get(rank - 1);
      boolean higherTier = config.maxTierByLevel.get(rank) > config.maxTierByLevel.get(rank - 1);
      assertThat(moreSlots || higherTier).as("Runic rank %s", rank + 1).isTrue();
    }
    assertThat(config.extraSlotsByLevel.getLast()).isEqualTo(2);
    assertThat(config.maxTierByLevel.getLast()).isEqualTo(3);
  }
}
