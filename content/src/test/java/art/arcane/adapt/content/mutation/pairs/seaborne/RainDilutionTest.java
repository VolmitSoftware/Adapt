package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Brewing, first ability: Rain Dilution drains harmful effects and feeds your own brews while wet. */
class RainDilutionTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Id BAD_OMEN = Id.minecraft("bad_omen");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBrewing.class, "brewing");
    sea.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    sea.bench.platform.host().effect(BAD_OMEN, EffectCategory.HARMFUL, false);
    for (Id helpful : new Id[]{SPEED, STRENGTH, RESISTANCE, INVISIBILITY}) {
      sea.bench.platform.host().effect(helpful, EffectCategory.BENEFICIAL, false);
    }
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void poisonWearsOffFasterAndOwnSpeedLastsLongerInTheRain() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 1, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    sea.drinkOwn(EffectInstance.of(SPEED, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(POISON).durationTicks()).isEqualTo(190);
    assertThat(sea.bench.player.effect(SPEED).durationTicks()).isEqualTo(205);
  }

  @Test
  void theLevelScalesTheDrainTheGainAndTheHold() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 2, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    sea.bench.player.addEffect(EffectInstance.of(BAD_OMEN, 200, 0));
    sea.drinkOwn(EffectInstance.of(SPEED, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(POISON).durationTicks()).isEqualTo(180);
    assertThat(sea.bench.player.effect(SPEED).durationTicks()).isEqualTo(230);
  }

  @Test
  void speedFromAPotionSomeoneElseBrewedGainsNoTime() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 1, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(SPEED, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(SPEED).durationTicks()).isEqualTo(200);
  }

  @Test
  void dryEffectsAreLeftAlone() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(POISON).durationTicks()).isEqualTo(200);
  }

  @Test
  void levelThreeRemovesAMobAppliedPoisonWhileWet() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    sea.bench.player.addEffect(EffectInstance.of(BAD_OMEN, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.hasEffect(POISON)).isFalse();
    assertThat(sea.bench.player.effect(BAD_OMEN).durationTicks()).isEqualTo(200);
  }

  @Test
  void levelTwoOnlyDrainsAMobAppliedPoison() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 2, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(POISON).durationTicks()).isEqualTo(180);
  }

  @Test
  void aPlayerThrownHarmfulEffectIsDrainedAtTripleSpeedNotRemoved() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(POISON, 200, 0));
    EffectOwners.record(sea.bench.player, POISON, UUID.randomUUID(), 0);

    ability.soak(sea.bench.player);
    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(POISON).durationTicks()).isEqualTo(120);
    assertThat(EffectOwners.owner(sea.bench.player, POISON)).isNotNull();
  }

  @Test
  void ownBrewedStrengthRisesOneAmplifierAfterTheSoakAndOnlyOnce() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    ability.getConfig().riseAfterMillis = 0L;
    sea.rain();
    sea.drinkOwn(EffectInstance.of(STRENGTH, 400, 0));

    ability.soak(sea.bench.player);
    assertThat(sea.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    ability.soak(sea.bench.player);
    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(sea.bench.player.effect(STRENGTH).durationTicks()).isGreaterThan(400);
  }

  @Test
  void aBrewDoesNotRiseBeforeTheSoakIsLongEnough() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    sea.rain();
    sea.drinkOwn(EffectInstance.of(STRENGTH, 400, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(STRENGTH).amplifier()).isZero();
  }

  @Test
  void aLowerLevelDoesNotRaiseBrews() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 2, RainDilution.class);
    ability.getConfig().riseAfterMillis = 0L;
    sea.rain();
    sea.drinkOwn(EffectInstance.of(STRENGTH, 400, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(STRENGTH).amplifier()).isZero();
  }

  @Test
  void resistanceNeverRisesAboveTwoAndInvisibilityIsUnchanged() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    ability.getConfig().riseAfterMillis = 0L;
    sea.rain();
    sea.drinkOwn(EffectInstance.of(RESISTANCE, 400, 1));
    sea.drinkOwn(EffectInstance.of(INVISIBILITY, 400, 0));

    ability.soak(sea.bench.player);
    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
    assertThat(sea.bench.player.effect(INVISIBILITY).amplifier()).isZero();
  }

  @Test
  void resistanceBrewedAtOneRisesToTwo() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    ability.getConfig().riseAfterMillis = 0L;
    sea.rain();
    sea.drinkOwn(EffectInstance.of(RESISTANCE, 400, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(RESISTANCE).amplifier()).isEqualTo(1);
  }

  @Test
  void aBoughtPotionIsNotRaised() {
    RainDilution ability = sea.ability(AbilitySlot.FIRST, 3, RainDilution.class);
    ability.getConfig().riseAfterMillis = 0L;
    sea.rain();
    sea.bench.player.addEffect(EffectInstance.of(STRENGTH, 400, 0));

    ability.soak(sea.bench.player);

    assertThat(sea.bench.player.effect(STRENGTH).amplifier()).isZero();
    assertThat(sea.bench.player.effect(STRENGTH).durationTicks()).isEqualTo(400);
  }
}
