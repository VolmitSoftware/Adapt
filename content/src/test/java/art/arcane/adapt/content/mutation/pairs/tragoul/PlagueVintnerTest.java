package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.PlagueNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Brewing, first ability: Plague Vintner carries a corpse's harmful brew effects through the plague. */
class PlagueVintnerTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private SignatureBench bench;
  private MockedStatic<Mutations> parents;
  private List<FakeLiving> crowd;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillBrewing.class));
    parents = LanceTestKit.parents(Map.of(PlagueNova.ID, 1));
    bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(WEAKNESS, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(LEVITATION, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    crowd = new ArrayList<>();
    for (int i = 0; i < 9; i++) {
      crowd.add(MutationKit.zombie(bench.world, 4.5D + i, SignatureBench.Y, 0.5D));
    }
  }

  @AfterEach
  void stop() {
    parents.close();
    bench.close();
  }

  @Test
  void aSlowedCorpsePassesItToTheSixNearestMobsAtTheFirstLevel() {
    learn(1);
    assertThat(bench.handler("tragoul", "brewing", AbilitySlot.FIRST, PlagueVintner.class)).isNotNull();

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

    for (int i = 0; i < 6; i++) {
      assertThat(crowd.get(i).hasEffect(SLOWNESS)).as("mob %d", i).isTrue();
    }
    assertThat(crowd.get(6).hasEffect(SLOWNESS)).isFalse();
    assertThat(crowd.get(0).effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(crowd.get(0).effect(SLOWNESS).durationTicks()).isEqualTo(200);
  }

  @Test
  void aShortEffectIsLengthenedToThePlagueTimeAtLevelOne() {
    learn(1);

    LanceTestKit.kill(bench, owned(WEAKNESS, 40, 0, 0), 2D);

    assertThat(crowd.get(0).effect(WEAKNESS).durationTicks()).isEqualTo(140);
  }

  @Test
  void theTopLevelReachesEightMobsAndSeventeenBlocks() {
    learn(3);
    FakeLiving far = MutationKit.zombie(bench.world, 3.5D + 16D, SignatureBench.Y, 0.5D);
    FakeLiving beyond = MutationKit.zombie(bench.world, 3.5D + 18D, SignatureBench.Y, 0.5D);

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

    assertThat(crowd.get(7).hasEffect(SLOWNESS)).isTrue();
    assertThat(crowd.get(8).hasEffect(SLOWNESS)).isFalse();
    assertThat(far.hasEffect(SLOWNESS)).isFalse();
    assertThat(beyond.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theReachGrowsWithTheLevel() {
    learn(1);
    FakeLiving edge = MutationKit.zombie(bench.world, 3.5D + 10D, SignatureBench.Y, 0.5D);
    FakeLiving past = MutationKit.zombie(bench.world, 3.5D + 12D, SignatureBench.Y, 0.5D);
    crowd.forEach((FakeLiving mob) -> mob.setHealth(0D));

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

    assertThat(edge.hasEffect(SLOWNESS)).isTrue();
    assertThat(past.hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aSecondGenerationRisesOnlyOneOverTheBrewAtLevelOne() {
    learn(1);

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 1, 1), 2D);

    assertThat(crowd.get(0).effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aSecondGenerationRisesTwoOverTheBrewAtTheTopLevel() {
    learn(3);

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 1, 1), 2D);

    assertThat(crowd.get(0).effect(SLOWNESS).amplifier()).isEqualTo(2);
    assertThat(EffectOwners.chain(crowd.get(0), SLOWNESS)).isEqualTo(2);
  }

  @Test
  void aCorpseOnItsLastGenerationPassesNothing() {
    learn(1);

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 3), 2D);

    assertThat(crowd.get(0).hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void theTopLevelAllowsAFourthGeneration() {
    learn(3);

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 3), 2D);

    assertThat(crowd.get(0).hasEffect(SLOWNESS)).isTrue();
    assertThat(EffectOwners.chain(crowd.get(0), SLOWNESS)).isEqualTo(4);
  }

  @Test
  void levitationIsCappedAtThreeSeconds() {
    learn(1);

    LanceTestKit.kill(bench, owned(LEVITATION, 400, 0, 0), 2D);

    assertThat(crowd.get(0).effect(LEVITATION).durationTicks()).isEqualTo(60);
  }

  @Test
  void anInstantEffectNeverSpreads() {
    learn(3);
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    corpse.addEffect(EffectInstance.of(INSTANT_DAMAGE, 1, 0));
    EffectOwners.record(corpse, INSTANT_DAMAGE, bench.player.uuid(), 0);

    LanceTestKit.kill(bench, corpse, 2D);

    assertThat(crowd.get(0).hasEffect(INSTANT_DAMAGE)).isFalse();
  }

  @Test
  void aBeneficialEffectNeverSpreads() {
    learn(3);

    LanceTestKit.kill(bench, owned(SPEED, 200, 0, 0), 2D);

    assertThat(crowd.get(0).hasEffect(SPEED)).isFalse();
  }

  @Test
  void anEffectNobodyAppliedNeverSpreads() {
    learn(3);
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    corpse.addEffect(EffectInstance.of(SLOWNESS, 200, 0));

    LanceTestKit.kill(bench, corpse, 2D);

    assertThat(crowd.get(0).hasEffect(SLOWNESS)).isFalse();
  }

  @Test
  void aPlayerStandingNearbyIsNeverInfected() {
    learn(3);
    FakePlayer bystander = bench.world.add(new FakePlayer("Bystander", new Loc(bench.world, 3.5D, SignatureBench.Y, 1.5D)));

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

    assertThat(bystander.hasEffect(SLOWNESS)).isFalse();
    assertThat(crowd.get(0).hasEffect(SLOWNESS)).isTrue();
  }

  @Test
  void aMobAlreadyCarryingTheEffectStrongerIsLeftAlone() {
    learn(1);
    crowd.get(0).addEffect(EffectInstance.of(SLOWNESS, 400, 3));

    LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

    assertThat(crowd.get(0).effect(SLOWNESS).amplifier()).isEqualTo(3);
    assertThat(crowd.get(1).effect(SLOWNESS).amplifier()).isEqualTo(1);
  }

  @Test
  void aHitByYourTippedArrowCreditsYouWithTheEffect() {
    learn(1);
    FakeLiving target = crowd.get(0);
    target.addEffect(EffectInstance.of(SLOWNESS, 100, 0));
    EntityPotionEffectEvent hit = new EntityPotionEffectEvent(target, SLOWNESS, null, EffectInstance.of(SLOWNESS, 100, 0),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.ATTACK);
    hit.setSource(bench.player);

    bench.adapt.post(hit);

    assertThat(EffectOwners.owner(target, SLOWNESS)).isEqualTo(bench.player.uuid());
    assertThat(EffectOwners.chain(target, SLOWNESS)).isZero();
  }

  @Test
  void aMilkOrFoodEffectCreditsNobody() {
    learn(1);
    FakeLiving target = crowd.get(0);
    target.addEffect(EffectInstance.of(SLOWNESS, 100, 0));
    EntityPotionEffectEvent other = new EntityPotionEffectEvent(target, SLOWNESS, null, EffectInstance.of(SLOWNESS, 100, 0),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.FOOD);
    other.setSource(bench.player);

    bench.adapt.post(other);

    assertThat(EffectOwners.owner(target, SLOWNESS)).isNull();
  }

  @Test
  void aSpreadSendsAWideCueAndOneStreakPerMob() {
    learn(1);

    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      LanceTestKit.kill(bench, owned(SLOWNESS, 200, 0, 0), 2D);

      assertThat(spy.named("plague_vintner").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 0))
          .hasSize(1);
      assertThat(spy.named("plague_vintner").stream().filter((TragoulCueSpy.Sent s) -> s.args().integer("phase", -1) == 1))
          .hasSize(6);
    }
  }

  private void learn(int level) {
    bench.ability("tragoul", "brewing", AbilitySlot.FIRST, level);
    bench.upgrade("tragoul", PlagueNova.class, 1);
  }

  private FakeLiving owned(Id effect, int ticks, int amplifier, int chain) {
    FakeLiving corpse = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    corpse.addEffect(EffectInstance.of(effect, ticks, amplifier));
    EffectOwners.record(corpse, effect, bench.player.uuid(), chain);
    return corpse;
  }
}
