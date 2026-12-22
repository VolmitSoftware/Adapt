package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeClouds;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Brewing, second ability: Tincture Bash breaks a harmful brew on the bashed target as a long cloud. */
class TinctureBashTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id HARMING = Id.minecraft("instant_damage");

  @TempDir
  Path data;

  private ShieldBench shield;
  private FakeClouds clouds;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
    clouds = FakeClouds.install();
    shield.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    shield.bench.platform.host().effect(HARMING, EffectCategory.HARMFUL, true);
    shield.bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    shield.bench.platform.host().potion(Id.minecraft("strong_poison"), EffectInstance.of(POISON, 432, 1));
    shield.bench.platform.host().potion(Id.minecraft("weakness"), EffectInstance.of(WEAKNESS, 1800, 0));
    shield.bench.platform.host().potion(Id.minecraft("harming"), EffectInstance.of(HARMING, 1, 0));
    shield.bench.platform.host().potion(Id.minecraft("strong_harming"), EffectInstance.of(HARMING, 1, 1));
  }

  @AfterEach
  void stop() {
    clouds.close();
    shield.close();
  }

  @Test
  void aBashSpendsOnePotionDosesTheTargetAndLeavesACloud() {
    shield.ability(AbilitySlot.SECOND, 1, TinctureBash.class);
    carry("splash_potion", "strong_poison", 2);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    bash(target);

    assertThat(shield.bench.player.inventory().item(0).amount()).isEqualTo(1);
    assertThat(clouds.spawned()).hasSize(1);
    assertThat(target.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(target.effect(POISON).durationTicks()).isEqualTo(432);
  }

  @Test
  void poisonTwoPulsesPoisonThreeOnACreatureAndPoisonTwoOnAPlayer() {
    shield.ability(AbilitySlot.SECOND, 1, TinctureBash.class);
    carry("lingering_potion", "strong_poison", 1);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    FakeLiving pack = shield.zombie(1.5D, 3.5D);
    FakePlayer rival = shield.bench.platform.player("Rival", -0.5D, SignatureBench.Y, 3.5D);

    bash(target);
    shield.bench.advance(5);

    assertThat(pack.effect(POISON).amplifier()).isEqualTo(2);
    assertThat(pack.effect(POISON).durationTicks()).isEqualTo(108);
    assertThat(rival.effect(POISON).amplifier()).isEqualTo(1);
  }

  @Test
  void weaknessOneGoesToTwoOnCreaturesOnly() {
    shield.ability(AbilitySlot.SECOND, 1, TinctureBash.class);
    carry("splash_potion", "weakness", 1);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    FakeLiving pack = shield.zombie(1.5D, 3.5D);
    FakePlayer rival = shield.bench.platform.player("Rival", -0.5D, SignatureBench.Y, 3.5D);

    bash(target);
    shield.bench.advance(5);

    assertThat(pack.effect(WEAKNESS).amplifier()).isEqualTo(1);
    assertThat(rival.effect(WEAKNESS).amplifier()).isEqualTo(0);
  }

  @Test
  void harmingIsNeverBoostedAndKeepsTheVanillaCloudLife() {
    shield.ability(AbilitySlot.SECOND, 3, TinctureBash.class);
    carry("lingering_potion", "strong_harming", 1);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    FakeLiving pack = shield.zombie(1.5D, 3.5D);

    bash(target);
    EntityRef cloud = clouds.spawned().getFirst();
    shield.bench.advance(5);

    assertThat(clouds.durationTicks(cloud)).isEqualTo(600);
    assertThat(pack.damageTaken()).isCloseTo(6D, within(1.0E-6D));
    shield.bench.advance(600);
    assertThat(cloud.isValid()).isFalse();
  }

  @Test
  void theCloudLastsTwiceVanillaAtTheFirstLevel() {
    shield.ability(AbilitySlot.SECOND, 1, TinctureBash.class);
    carry("splash_potion", "poison", 1);
    bash(shield.zombie(0.5D, 2.5D));
    EntityRef cloud = clouds.spawned().getFirst();

    assertThat(clouds.durationTicks(cloud)).isEqualTo(1200);
    shield.bench.advance(1000);
    assertThat(cloud.isValid()).isTrue();
  }

  @Test
  void theCloudLastsThreeTimesVanillaAtTheTopLevel() {
    shield.ability(AbilitySlot.SECOND, 3, TinctureBash.class);
    carry("splash_potion", "poison", 1);
    bash(shield.zombie(0.5D, 2.5D));

    assertThat(clouds.durationTicks(clouds.spawned().getFirst())).isEqualTo(1800);
  }

  @Test
  void aCloudWithOnlyPlayersInsideEndsAtOneAndAHalfTimesVanilla() {
    shield.ability(AbilitySlot.SECOND, 3, TinctureBash.class);
    carry("splash_potion", "poison", 1);
    FakePlayer rival = shield.bench.platform.player("Rival", 0.5D, SignatureBench.Y, 2.5D);

    bash(rival);
    EntityRef cloud = clouds.spawned().getFirst();
    shield.bench.advance(895);
    assertThat(cloud.isValid()).isTrue();
    shield.bench.advance(10);

    assertThat(cloud.isValid()).isFalse();
  }

  @Test
  void aBashWithoutAHarmfulPotionInTheHotbarIsAPlainBash() {
    shield.ability(AbilitySlot.SECOND, 1, TinctureBash.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);

    bash(target);

    assertThat(clouds.spawned()).isEmpty();
    assertThat(target.hasEffect(POISON)).isFalse();
  }

  private void carry(String type, String potion, int amount) {
    FakeItem item = new FakeItem(Id.minecraft(type), amount);
    item.setPotionContents(PotionContents.of(Id.minecraft(potion)));
    shield.shield();
    shield.bench.player.inventory().setItem(0, item);
  }

  private void bash(FakeLiving target) {
    BashLanded.post(shield.bench.player, target, BashLanded.Source.BULWARK_BASH);
  }
}
