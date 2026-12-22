package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Brewing, first ability: Brewed Impact turns every level of every helpful effect into damage. */
class BrewedImpactTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");

  @TempDir
  Path data;

  private KineticsBench k;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "brewing", SkillBrewing.class);
    k.bench.platform.host().effect(STRENGTH, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(HASTE, EffectCategory.BENEFICIAL, false);
    k.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    zombie = k.zombie(1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void aSmashCountsEveryLevelOfEveryHelpfulEffect() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 1));
    k.bench.player.addEffect(EffectInstance.of(SPEED, 3600, 1));

    assertThat(smashHit(10D)).isCloseTo(10D * (1D + 0.06D * 4D), within(1.0E-9D));
  }

  @Test
  void aSpearHitCountsThemToo() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdSpear();
    double plain = k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage();
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 1));

    double boosted = k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage();

    assertThat(boosted).isCloseTo(plain * 1.12D, within(1.0E-9D));
  }

  @Test
  void theBonusStopsAtTheCapForTheLevel() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 9));

    assertThat(smashHit(10D)).isCloseTo(13.6D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelAddsMorePerEffectLevelAndCapsHigher() {
    k.learn(AbilitySlot.FIRST, 3, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 1));
    double small = smashHit(10D);
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 9));
    double capped = smashHit(10D);

    assertThat(small).isCloseTo(12.4D, within(1.0E-9D));
    assertThat(capped).isCloseTo(17.2D, within(1.0E-9D));
  }

  @Test
  void harmfulEffectsAddNothing() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(POISON, 3600, 3));

    assertThat(smashHit(10D)).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void beaconEffectsCountOnlyTheHighestOnceInTotal() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(SPEED, 200, 1).withAmbient(true));
    k.bench.player.addEffect(EffectInstance.of(HASTE, 200, 0).withAmbient(true));
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, EffectInstance.INFINITE, 0));

    assertThat(smashHit(10D)).isCloseTo(10D * (1D + 0.06D * 2D), within(1.0E-9D));
  }

  @Test
  void aPlainMaceHitThatIsNoSmashIsLeftAlone() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(STRENGTH, 3600, 1));

    assertThat(k.bench.adapt.post(k.damage(zombie, "player_attack", 10D)).damage()).isEqualTo(10D);
  }

  @Test
  void withoutAnyHelpfulEffectNothingChanges() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();

    assertThat(smashHit(10D)).isEqualTo(10D);
  }

  @Test
  void swiftnessStillCountsTowardTheChargeLanceBonus() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving far = k.zombie(0.5D, 2.5D);
    double plain = k.bench.kit.hit(k.bench.player, far, 10D, false).damage();
    k.bench.player.addEffect(EffectInstance.of(SPEED, 200, 0));

    double swift = k.bench.kit.hit(k.bench.player, far, 10D, false).damage();

    assertThat(swift).isCloseTo(plain * 1.056D * 1.06D, within(1.0E-6D));
  }

  @Test
  void jumpBoostStillAddsHeightToTheSmash() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(JUMP_BOOST, 200, 1));

    k.smash(zombie, 2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(4F, within(1.0E-4F));
  }

  @Test
  void theBukkitSmashAddsTheHeightAndDensityDeltaOnce() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.inventory().mainHand().setEnchantment(Id.minecraft("density"), 2);
    k.bench.player.addEffect(EffectInstance.of(JUMP_BOOST, 200, 1));
    k.bench.player.setFallDistance(2F);
    try (var platform = k.bukkit()) {
      var cancelled = k.damage(zombie, "mace_smash", 10D);
      cancelled.setCancelled(true);
      assertThat(k.bench.adapt.post(cancelled).damage()).isEqualTo(10D);
      assertThat(k.bench.adapt.post(k.damage(zombie, "player_attack", 10D)).damage()).isEqualTo(10D);

      var hit = k.bench.adapt.post(k.damage(zombie, "mace_smash", 10D));
      k.bench.adapt.post(hit);
      assertThat(hit.damage()).isEqualTo(18D);
    }
  }

  /** A mod loader smash: the attempt first, then the hit in the same tick. */
  private double smashHit(double base) {
    k.bench.player.setFallDistance(6F);
    k.bench.adapt.post(new EntityAttemptSmashAttackEvent(k.bench.player, zombie, k.bench.player.inventory().mainHand(), true,
        UseResult.DEFAULT));
    return k.bench.adapt.post(k.damage(zombie, "player_attack", base)).damage();
  }
}
