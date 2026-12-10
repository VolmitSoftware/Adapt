package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Kinetics leading Brewing: Brewed Impact, Tipped Spear and Driven In. */
class BrewingPairsTest {
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private KineticsBench k;

  @BeforeEach
  void start() {
    k = new KineticsBench(data, "brewing", SkillBrewing.class);
    k.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    k.close();
  }

  @Test
  void brewedImpactCountsSwiftnessTowardTheSpearHit() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeLiving zombie = k.zombie(0.5D, 2.5D);
    double plain = k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage();
    k.bench.player.addEffect(EffectInstance.of(Id.minecraft("speed"), 200, 0));

    double swift = k.bench.kit.hit(k.bench.player, zombie, 10D, false).damage();

    assertThat(swift).isCloseTo(plain * 1.056D, within(1.0E-6D));
  }

  @Test
  void brewedImpactAddsJumpBoostHeightToTheSmash() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.addEffect(EffectInstance.of(Id.minecraft("jump_boost"), 200, 1));

    k.smash(k.zombie(1.5D, 0.5D), 2F);

    assertThat(k.bench.player.fallDistance()).isCloseTo(4F, within(1.0E-4F));
  }

  @Test
  void brewedImpactAddsTheBukkitHeightAndDensityDeltaOnce() {
    k.learn(AbilitySlot.FIRST, 1, BrewedImpact.class);
    k.holdMace();
    k.bench.player.inventory().mainHand().setEnchantment(Id.minecraft("density"), 2);
    k.bench.player.addEffect(EffectInstance.of(Id.minecraft("jump_boost"), 200, 1));
    k.bench.player.setFallDistance(2F);
    FakeLiving target = k.zombie(1.5D, 0.5D);
    try (var platform = k.bukkit()) {
      var cancelled = k.damage(target, "mace_smash", 10D);
      cancelled.setCancelled(true);
      assertThat(k.bench.adapt.post(cancelled).damage()).isEqualTo(10D);
      assertThat(k.bench.adapt.post(k.damage(target, "player_attack", 10D)).damage()).isEqualTo(10D);

      var hit = k.bench.adapt.post(k.damage(target, "mace_smash", 10D));
      k.bench.adapt.post(hit);
      k.smash(target, 2F);
      assertThat(hit.damage()).isEqualTo(18D);
      assertThat(k.bench.player.fallDistance()).isCloseTo(2F, within(1.0E-4F));
    }
  }

  @Test
  void tippedSpearGivesThePinnedTargetTheArrowsEffect() {
    k.learn(AbilitySlot.SECOND, 1, TippedSpear.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeItem arrow = FakeItem.of("tipped_arrow");
    arrow.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(POISON, 400, 1))));
    k.bench.player.inventory().setItem(5, arrow);
    FakeLiving zombie = k.zombie(0.5D, 4.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(60);
    assertThat(k.bench.player.inventory().first(Id.minecraft("tipped_arrow"))).isNegative();
  }

  @Test
  void tippedSpearNeedsThePinBand() {
    k.learn(AbilitySlot.SECOND, 1, TippedSpear.class);
    k.bench.upgrade("kinetics", Lancer.class, 1);
    k.holdSpear();
    FakeItem arrow = FakeItem.of("tipped_arrow");
    arrow.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(POISON, 400, 1))));
    k.bench.player.inventory().setItem(5, arrow);
    FakeLiving zombie = k.zombie(0.5D, 1.5D);

    k.bench.kit.hit(k.bench.player, zombie, 4D, false);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void drivenInDoublesTheHarmfulEffectUpToTheCap() {
    k.learn(AbilitySlot.THIRD, 1, DrivenIn.class);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.addEffect(EffectInstance.of(POISON, 300, 0));

    k.smash(zombie, 4F);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(500);
  }

  @Test
  void drivenInLeavesHelpfulEffects() {
    k.learn(AbilitySlot.THIRD, 1, DrivenIn.class);
    k.holdMace();
    FakeLiving zombie = k.zombie(1.5D, 0.5D);
    zombie.addEffect(EffectInstance.of(Id.minecraft("regeneration"), 300, 0));

    k.smash(zombie, 4F);

    assertThat(zombie.effect(Id.minecraft("regeneration")).durationTicks()).isEqualTo(300);
  }
}
