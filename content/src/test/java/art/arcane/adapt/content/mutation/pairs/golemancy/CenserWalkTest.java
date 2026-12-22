package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CenserWalkTest extends GolemAbilityTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id POISON = Id.minecraft("poison");
  private static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  private static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  private static final long PULSE = 3_000L;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillBrewing.class;
  }

  @Override
  String partner() {
    return "brewing";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  private CenserWalk censer() {
    bench.platform.host().effect(STRENGTH, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    bench.platform.host().effect(INSTANT_HEALTH, EffectCategory.BENEFICIAL, true);
    bench.platform.host().effect(INSTANT_DAMAGE, EffectCategory.HARMFUL, true);
    return handler(CenserWalk.class);
  }

  @Test
  void aSplashOnYourGolemWearsAsAnAuraAndLeavesTheGolemUndosed() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);

    splash(bench.player, golem, strength());
    golem.mob().addEffect(strength());
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(golem.mob().hasEffect(STRENGTH)).isFalse();
    assertThat(bench.player.effect(STRENGTH)).isNotNull();
    assertThat(bench.player.effect(STRENGTH).amplifier()).isEqualTo(1);
  }

  @Test
  void aSplashItDoesNotOwnOrAnotherPlayersPotionBehavesVanilla() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakePlayer stranger = bench.platform.player("Stranger", 6.5D, SignatureBench.Y, 6.5D);

    splash(stranger, golem, strength());
    golem.mob().addEffect(strength());
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(golem.mob().hasEffect(STRENGTH)).isTrue();
    assertThat(bench.player.effect(STRENGTH)).isNull();
  }

  @Test
  void aHelpfulAuraReachesYouYourPetsAndYourTeamButNotOtherPlayers() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakePlayer mate = bench.platform.player("Mate", 3.5D, SignatureBench.Y, 1.5D);
    FakePlayer stranger = bench.platform.player("Stranger", 2.5D, SignatureBench.Y, 2.5D);
    bench.player.addTeammate(mate);
    FakeLiving wolf = mob("wolf", 3.5D, -0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());

    splash(bench.player, golem, strength());
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(bench.player.effect(STRENGTH)).isNotNull();
    assertThat(mate.effect(STRENGTH)).isNotNull();
    assertThat(wolf.effect(STRENGTH)).isNotNull();
    assertThat(stranger.effect(STRENGTH)).isNull();
  }

  @Test
  void aHarmfulAuraDosesHostileMobsOnly() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    FakeLiving wolf = mob("wolf", 3.5D, -0.5D);
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(bench.player.uuid());
    FakePlayer stranger = bench.platform.player("Stranger", 2.5D, SignatureBench.Y, 2.5D);

    splash(bench.player, golem, EffectInstance.of(POISON, 900, 1));
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(zombie.effect(POISON)).isNotNull();
    assertThat(zombie.effect(POISON).amplifier()).isEqualTo(1);
    assertThat(wolf.effect(POISON)).isNull();
    assertThat(stranger.effect(POISON)).isNull();
    assertThat(bench.player.effect(POISON)).isNull();
    assertThat(golem.mob().hasEffect(POISON)).isFalse();
  }

  @Test
  void instantHealingPaysFourQuarterPulses() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    bench.player.setHealth(4D);

    splash(bench.player, golem, EffectInstance.of(INSTANT_HEALTH, 1, 1));
    bench.advance(2);
    long start = System.currentTimeMillis() + 1L;
    for (int pulse = 0; pulse < 6; pulse++) {
      censer.pulse(bench.player, start + pulse * PULSE);
    }

    assertThat(bench.player.health()).isEqualTo(4D + 8D);
  }

  @Test
  void aLowerLevelAuraStopsShortOfAMobTheTopLevelReaches() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);

    splash(bench.player, golem, EffectInstance.of(POISON, 900, 0));
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(zombie.effect(POISON)).isNull();
  }

  @Test
  void theTopLevelAuraReachesFartherAndCarriesTwoBrews() {
    learn(3);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 6.5D, 0.5D);

    splash(bench.player, golem, EffectInstance.of(POISON, 900, 0));
    splash(bench.player, golem, strength());
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(zombie.effect(POISON)).isNotNull();
    assertThat(bench.player.effect(STRENGTH)).isNotNull();
  }

  @Test
  void carrierAndSlotLimitsHoldAtLevelOne() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem first = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    GolemRig.Golem second = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 1.5D);
    GolemRig.Golem third = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 2.5D);

    splash(bench.player, first, strength());
    splash(bench.player, second, strength());
    splash(bench.player, third, strength());
    third.mob().addEffect(strength());
    splash(bench.player, first, EffectInstance.of(POISON, 900, 0));
    FakeLiving zombie = mob("zombie", 3.5D, 0.5D);
    bench.advance(2);
    censer.pulse(bench.player, System.currentTimeMillis() + 1L);

    assertThat(third.mob().hasEffect(STRENGTH)).isTrue();
    assertThat(zombie.effect(POISON)).isNotNull();
  }

  @Test
  void aLingeringPotionLastsHalfAgainAsLongAndTheCloudIsTakenAway() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), new Loc(bench.world, 2.5D, SignatureBench.Y, 0.5D)));
    FakeItem item = FakeItem.of("lingering_potion");
    item.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(strength())));
    FakeProjectile bottle = bench.world.add(new FakeProjectile(Id.minecraft("lingering_potion"), cloud.location()));
    bottle.setShooter(bench.player);

    bench.adapt.post(new LingeringPotionSplashEvent(bottle, item, cloud));
    long soaked = System.currentTimeMillis();
    censer.pulse(bench.player, soaked + 40_000L);
    bench.player.removeEffect(STRENGTH);
    censer.pulse(bench.player, soaked + 50_000L);

    assertThat(cloud.isValid()).isFalse();
    assertThat(bench.player.effect(STRENGTH)).isNull();
  }

  @Test
  void aPlainSplashEndsAfterItsThirtySeconds() {
    learn(1);
    CenserWalk censer = censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);

    splash(bench.player, golem, strength());
    long soaked = System.currentTimeMillis();
    censer.pulse(bench.player, soaked + 29_000L);
    assertThat(bench.player.effect(STRENGTH)).isNotNull();
    bench.player.removeEffect(STRENGTH);
    censer.pulse(bench.player, soaked + 35_000L);

    assertThat(bench.player.effect(STRENGTH)).isNull();
  }

  @Test
  void withoutTheAbilityTheGolemIsDosedAsInVanilla() {
    mutateOnly();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);

    splash(bench.player, golem, strength());
    golem.mob().addEffect(strength());
    bench.advance(2);

    assertThat(golem.mob().hasEffect(STRENGTH)).isTrue();
  }

  @Test
  void theSoakPlaysItsOwnCue() {
    learn(1);
    censer();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 2.5D, 0.5D);
    List<AdaptEffectEvent> seen = watchCues();

    splash(bench.player, golem, strength());

    assertThat(named(seen, GolemancyDeclarations.CUE_CENSER_WALK)).isNotEmpty();
  }

  private static EffectInstance strength() {
    return EffectInstance.of(STRENGTH, 1800, 1);
  }

  private PotionSplashEvent splash(LivingRef thrower, GolemRig.Golem target, EffectInstance... effects) {
    FakeItem item = FakeItem.of("splash_potion");
    item.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(effects)));
    FakeProjectile bottle = bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), target.mob().location()));
    bottle.setShooter(thrower);
    Map<LivingRef, Double> affected = Map.of(target.mob(), 1.0D);
    return bench.adapt.post(new PotionSplashEvent(bottle, item, List.of(effects), affected));
  }
}
