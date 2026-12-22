package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Brewing, second ability: Slow Drip drinks beneficial ender chest potions as effects run low. */
class SlowDripTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id NIGHT_VISION = Id.minecraft("night_vision");
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id HEALTH_BOOST = Id.minecraft("health_boost");
  private static final Id ABSORPTION = Id.minecraft("absorption");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillBrewing.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    for (Id beneficial : List.of(SPEED, STRENGTH, HASTE, NIGHT_VISION, RESISTANCE, HEALTH_BOOST, ABSORPTION)) {
      bench.platform.host().effect(beneficial, EffectCategory.BENEFICIAL, false);
    }
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().potion(Id.minecraft("swiftness"), EffectInstance.of(SPEED, 3600, 1));
    bench.platform.host().potion(Id.minecraft("strength"), EffectInstance.of(STRENGTH, 3600, 0));
    bench.platform.host().potion(Id.minecraft("hasty"), EffectInstance.of(HASTE, 3600, 0));
    bench.platform.host().potion(Id.minecraft("vision"), EffectInstance.of(NIGHT_VISION, 3600, 0));
    bench.platform.host().potion(Id.minecraft("long_speed"), EffectInstance.of(SPEED, 7200, 0));
    bench.platform.host().potion(Id.minecraft("resist_two"), EffectInstance.of(RESISTANCE, 400, 1));
    bench.platform.host().potion(Id.minecraft("boost_two"), EffectInstance.of(HEALTH_BOOST, 3600, 1));
    bench.platform.host().potion(Id.minecraft("absorbing"), EffectInstance.of(ABSORPTION, 3600, 0));
    bench.platform.host().potion(Id.minecraft("turtle_master"), EffectInstance.of(SLOWNESS, 400, 3),
        EffectInstance.of(RESISTANCE, 400, 2));
    bench.platform.host().potion(Id.minecraft("healing"), EffectInstance.of(INSTANT_HEALTH, 1, 0));
    bench.platform.host().potion(Id.minecraft("swift_haste"), EffectInstance.of(SPEED, 3600, 0),
        EffectInstance.of(HASTE, 3600, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBottleDripsAtItsOwnLevelForTwiceItsTimeAndLeavesAnEmptyBottle() {
    learn(1);
    bench.player.enderChest().addItem(potion("swiftness", 1));

    drip();

    EffectInstance speed = bench.player.effect(SPEED);
    assertThat(speed).isNotNull();
    assertThat(speed.amplifier()).isEqualTo(1);
    assertThat(speed.durationTicks()).isEqualTo(7200);
    assertThat(bench.player.enderChest().contains(GLASS_BOTTLE, 1)).isTrue();
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 1)).isFalse();
  }

  @Test
  void theMultiplierIsTwoAndAHalfAtLevelTwo() {
    learn(2);
    bench.player.enderChest().addItem(potion("strength", 1));
    drip();
    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(9000);
  }

  @Test
  void theMultiplierIsThreeAtLevelThree() {
    learn(3);
    bench.player.enderChest().addItem(potion("strength", 1));
    drip();
    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(10_800);
  }

  @Test
  void levelOneRunsTwoEffectsAtOnce() {
    learn(1);
    bench.player.enderChest().addItem(potion("swiftness", 1));
    bench.player.enderChest().addItem(potion("strength", 1));
    bench.player.enderChest().addItem(potion("hasty", 1));

    drip();

    assertThat(List.of(bench.player.hasEffect(SPEED), bench.player.hasEffect(STRENGTH), bench.player.hasEffect(HASTE)))
        .containsExactlyInAnyOrder(true, true, false);
  }

  @Test
  void levelThreeRunsFourEffectsAtOnce() {
    learn(3);
    bench.player.enderChest().addItem(potion("swiftness", 1));
    bench.player.enderChest().addItem(potion("strength", 1));
    bench.player.enderChest().addItem(potion("hasty", 1));
    bench.player.enderChest().addItem(potion("vision", 1));

    drip();

    assertThat(bench.player.effects()).hasSize(4);
  }

  @Test
  void aBottleWithTwoEffectsTakesTwoSlotsAndDripsWhole() {
    learn(1);
    bench.player.enderChest().addItem(potion("swift_haste", 1));
    bench.player.enderChest().addItem(potion("strength", 1));

    drip();

    assertThat(bench.player.hasEffect(SPEED)).isTrue();
    assertThat(bench.player.hasEffect(HASTE)).isTrue();
    assertThat(bench.player.hasEffect(STRENGTH)).as("both slots are taken").isFalse();
  }

  @Test
  void harmfulMixesInstantAndAbsorptionBottlesNeverDrip() {
    learn(3);
    bench.player.enderChest().addItem(potion("turtle_master", 1));
    bench.player.enderChest().addItem(potion("healing", 1));
    bench.player.enderChest().addItem(potion("absorbing", 1));

    drip();

    assertThat(bench.player.effects()).isEmpty();
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 3)).isTrue();
  }

  @Test
  void resistanceAndHealthBoostBottlesDripAtLevelOneWhateverTheyHold() {
    learn(2);
    bench.player.enderChest().addItem(potion("resist_two", 1));
    bench.player.enderChest().addItem(potion("boost_two", 1));

    drip();

    assertThat(bench.player.effect(RESISTANCE).amplifier()).isZero();
    assertThat(bench.player.effect(HEALTH_BOOST).amplifier()).isZero();
  }

  @Test
  void aBottleWithALongerWrittenTimeIsUsedAsWritten() {
    learn(1);
    bench.player.enderChest().addItem(potion("long_speed", 1));

    drip();

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(14_400);
  }

  @Test
  void anEffectLowOnTimeDrawsTheNextBottleAtOnce() {
    learn(1);
    bench.player.enderChest().addItem(potion("strength", 2));
    drip();
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 1)).isTrue();
    drip();
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 1)).as("still plenty left").isTrue();

    bench.player.addEffect(EffectInstance.of(STRENGTH, 40, 0));
    bench.player.removeEffect(STRENGTH);
    bench.player.addEffect(EffectInstance.of(STRENGTH, 40, 0));
    drip();

    assertThat(bench.player.effect(STRENGTH).durationTicks()).isEqualTo(7200);
    assertThat(bench.player.enderChest().contains(Id.minecraft("potion"), 1)).isFalse();
  }

  @Test
  void aPotionDrunkByHandTakesTheEffectOverAndFreesItsSlot() {
    learn(1);
    bench.player.enderChest().addItem(potion("swiftness", 1));
    bench.player.enderChest().addItem(potion("strength", 1));
    drip();
    bench.player.addEffect(EffectInstance.of(SPEED, 20_000, 1));
    bench.player.enderChest().addItem(potion("hasty", 1));

    drip();

    assertThat(bench.player.hasEffect(HASTE)).isTrue();
  }

  @Test
  void milkPausesTheDripForTenSeconds() {
    learn(1);
    bench.player.enderChest().addItem(potion("strength", 1));
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, STRENGTH, null, null,
        EntityPotionEffectEvent.Action.CLEARED, EntityPotionEffectEvent.Cause.MILK));

    drip();
    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
    clock.advance(9_000L);
    drip();
    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
    clock.advance(1_500L);
    drip();
    assertThat(bench.player.hasEffect(STRENGTH)).isTrue();
  }

  @Test
  void nothingDripsInCreativeAndEachEffectHasItsOwnSwitch() {
    learn(1);
    bench.player.enderChest().addItem(potion("strength", 1));
    bench.player.setGameMode(GameMode.CREATIVE);
    drip();
    assertThat(bench.player.hasEffect(STRENGTH)).isFalse();
    bench.player.setGameMode(GameMode.SURVIVAL);

    SlowDrip handler = bench.handler("rift", "brewing", AbilitySlot.SECOND, SlowDrip.class);
    assertThat(handler.getPlayerPreferences()).hasSizeGreaterThan(1);
  }

  @Test
  void drippedEffectsAreSkippedByTimeLordsStretch() throws Exception {
    learn(1);
    bench.player.enderChest().addItem(potion("strength", 1));
    drip();

    Method skipped = TimeLord.class.getDeclaredMethod("skipped", art.arcane.adapt.platform.entity.PlayerRef.class, Id.class);
    skipped.setAccessible(true);
    assertThat((boolean) skipped.invoke(null, bench.player, STRENGTH)).isTrue();
    assertThat((boolean) skipped.invoke(null, bench.player, SPEED)).isFalse();
  }

  private void learn(int level) {
    bench.ability("rift", "brewing", AbilitySlot.SECOND, level);
    assertThat(bench.handler("rift", "brewing", AbilitySlot.SECOND, SlowDrip.class)).isNotNull();
  }

  private void drip() {
    bench.handler("rift", "brewing", AbilitySlot.SECOND, SlowDrip.class).onTick();
    bench.advance(2);
  }

  private static FakeItem potion(String type, int amount) {
    FakeItem bottle = FakeItem.of("potion");
    bottle.setPotionContents(PotionContents.of(Id.minecraft(type)));
    bottle.setAmount(amount);
    return bottle;
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
