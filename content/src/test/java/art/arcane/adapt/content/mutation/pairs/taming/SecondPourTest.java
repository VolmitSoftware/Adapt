package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.upgraded.Apothecary;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Brewing, second ability: a helpful splash stays on your pets and bursts again on each kill they make. */
class SecondPourTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id HEALING = Id.minecraft("instant_health");
  private static final Id POISON = Id.minecraft("poison");
  private static final int THROWN = 3600;

  @TempDir
  Path data;

  private PetBench pets;
  private Clock clock;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBrewing.class, "brewing", AbilitySlot.SECOND);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(pets.bench.adapt.core(), "systemClock", clock);
    pets.bench.platform.host().effect(STRENGTH, EffectCategory.BENEFICIAL, false);
    pets.bench.platform.host().effect(HEALING, EffectCategory.BENEFICIAL, true);
    pets.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void learn(int level) {
    pets.learn(level);
    pets.upgrade("brewing", Apothecary.class, 1);
  }

  private PotionSplashEvent splash(List<EffectInstance> effects, LivingRef... touched) {
    FakeProjectile potion = pets.bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), new Loc(pets.bench.world, 0.5D, 62D, 0.5D)));
    potion.setShooter(pets.player);
    Map<LivingRef, Double> affected = new LinkedHashMap<>();
    for (LivingRef living : touched) {
      affected.put(living, 1D);
    }
    return pets.bench.adapt.post(new PotionSplashEvent(potion, FakeItem.of("splash_potion"), effects, affected));
  }

  private static List<EffectInstance> strength() {
    return List.of(EffectInstance.of(STRENGTH, THROWN, 1));
  }

  private PetMob prey(double x) {
    return pets.enemy("zombie", x, 0.5D);
  }

  @Test
  void aKillByACarryingPetBurstsThePotionOnYouAtTheThrownAmplifier() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    splash(strength(), wolf);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(pets.player.effect(STRENGTH).durationTicks()).isEqualTo(THROWN / 2);
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo(THROWN / 2);
  }

  @Test
  void theBurstSendsItsOwnCueAndTheCarryAnAttachedOne() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      splash(strength(), wolf);
      assertThat(cues.named("second_pour_carry")).hasSize(1);
      assertThat(cues.named("second_pour").getFirst().args().flag("mark")).isTrue();

      pets.kill(prey(3.5D), wolf);

      List<TamingCueSpy.Sent> bursts = cues.named("second_pour").stream().filter((TamingCueSpy.Sent sent) -> !sent.args().flag("mark")).toList();
      assertThat(bursts).hasSize(1);
      assertThat(bursts.getFirst().args().number("radius", 0D)).isEqualTo(5D);
    }
  }

  @Test
  void aLevelChangeScalesTheLengthTheRadiusAndTheBurstCap() {
    learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.moveTo(pets.player.location().add(0D, 0D, -5D));
    splash(strength(), wolf);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.effect(STRENGTH).durationTicks()).as("seven blocks reach the player at level 3").isEqualTo((int) Math.round(THROWN * 0.8D));
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo((int) Math.round(THROWN * 0.8D));
  }

  @Test
  void aFarOwnerIsOutsideTheLevelOneRadius() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.player.moveTo(pets.player.location().add(0D, 0D, -5D));
    splash(strength(), wolf);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
    assertThat(wolf.hasEffect(STRENGTH)).isTrue();
  }

  @Test
  void aThrowBurstsItsCapAndNoMore() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      splash(strength(), wolf);
      TamingCueSpy.Sent carry = cues.named("second_pour_carry").getFirst();

      for (int kills = 0; kills < 5; kills++) {
        pets.kill(prey(3.5D), wolf);
      }

      long bursts = cues.named("second_pour").stream().filter((TamingCueSpy.Sent sent) -> !sent.args().flag("mark")).count();
      assertThat(bursts).isEqualTo(3);
      assertThat(carry.attach().active()).as("a spent throw stops being carried").isFalse();
    }
  }

  @Test
  void theTopLevelBurstsFiveTimes() {
    learn(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      splash(strength(), wolf);

      for (int kills = 0; kills < 7; kills++) {
        pets.kill(prey(3.5D), wolf);
      }

      assertThat(cues.named("second_pour").stream().filter((TamingCueSpy.Sent sent) -> !sent.args().flag("mark")).count()).isEqualTo(5);
    }
  }

  @Test
  void aBurstRefreshesWhatYouHaveAndNeverStacks() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    splash(strength(), wolf);
    pets.player.addEffect(EffectInstance.of(STRENGTH, 100, 1));

    pets.kill(prey(3.5D), wolf);
    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(pets.player.effect(STRENGTH).durationTicks()).isEqualTo(THROWN / 2);
  }

  @Test
  void anInstantHealthBurstHealsHalfTheThrownAmount() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(5D);
    pets.player.setHealth(10D);
    splash(List.of(EffectInstance.of(HEALING, 1, 1)), wolf);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.health()).isEqualTo(14D);
    assertThat(wolf.health()).isEqualTo(9D);
  }

  @Test
  void aHarmfulOrMixedPotionIsNotCarried() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      splash(List.of(EffectInstance.of(POISON, 200, 0)), wolf);
      splash(List.of(EffectInstance.of(STRENGTH, THROWN, 1), EffectInstance.of(POISON, 200, 0)), wolf);

      assertThat(cues.named("second_pour_carry")).isEmpty();
    }
    pets.kill(prey(3.5D), wolf);
    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
  }

  @Test
  void onlyYourOwnPetsCarryIt() {
    learn(1);
    PetMob stranger = PetMob.pet(pets.bench.platform, pets.bench.platform.player("Other", 9.5D, 61D, 9.5D), 1.5D, 0.5D);
    PetMob wolf = pets.wolf(-1.5D, 0.5D);
    splash(strength(), stranger);

    pets.kill(prey(3.5D), stranger);
    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.hasEffect(STRENGTH)).as("the stranger's pet carries nothing and your untouched pet carries nothing").isFalse();
  }

  @Test
  void aPetThePotionMissedBurstsNothing() {
    learn(1);
    PetMob touched = pets.wolf(1.5D, 0.5D);
    PetMob missed = pets.wolf(-1.5D, 0.5D);
    splash(strength(), touched);

    pets.kill(prey(3.5D), missed);

    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
  }

  @Test
  void aKillAfterTheWindowBurstsNothing() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    splash(strength(), wolf);
    clock.advance(30_001L);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
  }

  @Test
  void aFarmedKillBurstsNothingAndKeepsTheBurst() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    splash(strength(), wolf);
    PetMob farmed = prey(3.5D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    pets.kill(farmed, wolf);
    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();

    pets.kill(prey(3.5D), wolf);
    assertThat(pets.player.hasEffect(STRENGTH)).isTrue();
  }

  @Test
  void aNewSplashReplacesTheCarriedOne() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    pets.bench.platform.host().effect(Id.minecraft("speed"), EffectCategory.BENEFICIAL, false);
    splash(strength(), wolf);
    splash(List.of(EffectInstance.of(Id.minecraft("speed"), 1200, 0)), wolf);

    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
  }

  @Test
  void aBurstOpensNoNewWindowAndTheCarryEndsOnTime() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      splash(strength(), wolf);
      TamingCueSpy.Sent carry = cues.named("second_pour_carry").getFirst();
      clock.advance(20_000L);
      pets.kill(prey(3.5D), wolf);
      clock.advance(10_001L);
      pets.bench.advance(600);

      assertThat(carry.attach().active()).isFalse();
      pets.kill(prey(3.5D), wolf);
      assertThat(cues.named("second_pour").stream().filter((TamingCueSpy.Sent sent) -> !sent.args().flag("mark")).count()).isEqualTo(1);
    }
  }

  @Test
  void aLingeringCloudCarriesOnceNoMatterHowManyRoundsTouchThePet() {
    learn(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    FakeEntity cloud = pets.bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), wolf.location()));
    try (TamingCueSpy cues = new TamingCueSpy()) {
      for (int round = 0; round < 4; round++) {
        pets.bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, pets.player, null, strength(), List.of(wolf)));
      }
      assertThat(cues.named("second_pour_carry")).hasSize(1);

      for (int kills = 0; kills < 6; kills++) {
        pets.kill(prey(3.5D), wolf);
      }
      assertThat(cues.named("second_pour").stream().filter((TamingCueSpy.Sent sent) -> !sent.args().flag("mark")).count()).isEqualTo(3);
    }
  }

  @Test
  void aThrowWithoutTheMutationLevelDoesNothing() {
    pets.mutateOnly();
    pets.upgrade("brewing", Apothecary.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    splash(strength(), wolf);
    pets.kill(prey(3.5D), wolf);

    assertThat(pets.player.hasEffect(STRENGTH)).isFalse();
    assertThat(wolf.hasEffect(STRENGTH)).isFalse();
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
