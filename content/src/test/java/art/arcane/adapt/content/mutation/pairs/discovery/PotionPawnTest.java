package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.RecordingFx;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Brewing, second ability: Potion Pawn drinks a stronger healing potion for a save and charges no levels. */
class PotionPawnTest {
  private static final Id POTION = Id.minecraft("potion");
  private static final int START_LEVELS = 30;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBrewing.class));
    BrewBench.registries(bench);
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(START_LEVELS);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.ability("discovery", "brewing", AbilitySlot.SECOND, level);
    assertThat(bench.handler("discovery", "brewing", AbilitySlot.SECOND, PotionPawn.class)).isNotNull();
  }

  @Test
  void aSaveDrinksTheRegenerationPotionOneLevelStrongerAndTakesNoLevels() {
    learn(1);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
    assertThat(bench.player.effect(BrewBench.REGENERATION)).satisfies((EffectInstance effect) -> {
      assertThat(effect.amplifier()).isEqualTo(1);
      assertThat(effect.durationTicks()).isEqualTo(900);
    });
    assertThat(bench.count(POTION)).isZero();
    assertThat(bench.count(Id.minecraft("glass_bottle"))).isEqualTo(1);
  }

  @Test
  void healingTwoIsDrunkAsHealingThree() {
    learn(1);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.INSTANT_HEALTH, 1, 1)));
    bench.player.setHealth(5D);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.health()).isGreaterThan(15D);
    assertThat(bench.player.level()).isEqualTo(START_LEVELS);
  }

  @Test
  void theBoostStopsAtLevelThree() {
    learn(1);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 2)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.effect(BrewBench.REGENERATION).amplifier()).isEqualTo(2);
  }

  @Test
  void theStrongestHealingPotionIsTheOneDrunk() {
    learn(1);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.ABSORPTION, 1200, 1)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.hasEffect(BrewBench.ABSORPTION)).isTrue();
    assertThat(bench.player.hasEffect(BrewBench.REGENERATION)).isFalse();
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void withoutAPotionTheSaveChargesItsNormalLevels() {
    learn(1);

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isLessThan(START_LEVELS);
  }

  @Test
  void otherPotionsAreLeftAlone() {
    learn(3);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.SPEED, 3600, 0)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(bench.player.level()).isLessThan(START_LEVELS);
    assertThat(bench.count(POTION)).isEqualTo(1);
  }

  @Test
  void theTopLevelSharesTheDrinkWithAlliesBeside() {
    learn(3);
    FakeLiving wolf = DiscoveryMob.pet(bench, bench.player, 2.5D, 0.5D);
    FakeLiving stranger = DiscoveryMob.zombie(bench, 1.5D, 0.5D);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(wolf.hasEffect(BrewBench.REGENERATION)).isTrue();
    assertThat(stranger.hasEffect(BrewBench.REGENERATION)).isFalse();
  }

  @Test
  void belowTheTopLevelAlliesGetNothing() {
    learn(2);
    FakeLiving wolf = DiscoveryMob.pet(bench, bench.player, 2.5D, 0.5D);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.REGENERATION, 900, 0)));

    DiscoveryBench.nearlyFatal(bench);

    assertThat(wolf.hasEffect(BrewBench.REGENERATION)).isFalse();
  }

  @Test
  void theDrunkBottleTipsOnThePlayerInThePotionsColour() {
    learn(1);
    bench.player.inventory().addItem(BrewBench.potion(EffectInstance.of(BrewBench.INSTANT_HEALTH, 1, 0)));
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "potion_pawn");
    bench.platform.fx().clear();

    DiscoveryBench.nearlyFatal(bench);

    assertThat(cues).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.entity()).isSameAs(bench.player);
      assertThat(event.args().color("tint", null)).isEqualTo(new Rgb(0xF8, 0x24, 0x23));
      assertThat(event.args().flag("splash")).isFalse();
    });
    assertThat(bench.platform.fx().particles()).noneMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("heart")));
    assertThat(bench.platform.fx().particles()).anyMatch((RecordingFx.Particle p) -> p.spec().type().equals(Id.minecraft("dust")));
  }
}
