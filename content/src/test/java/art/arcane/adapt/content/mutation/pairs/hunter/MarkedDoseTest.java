package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.BLINDNESS;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.POISON;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.SLOWNESS;
import static art.arcane.adapt.content.mutation.pairs.hunter.BrewingHunterKit.WEAKNESS;
import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Brewing, first ability: Marked Dose turns a harmful splash into a blood trail and a ramp floor. */
class MarkedDoseTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ApexPredator apex;
  private List<AdaptEffectEvent> cues;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "brewing", SkillBrewing.class);
    BrewingHunterKit.registries(hunter.bench.platform);
    cues = hunter.cues(HunterPairCues.MARKED_DOSE);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  private void learn(int level) {
    hunter.learn(AbilitySlot.FIRST, level);
    hunter.bench.upgrade("brewing", WitchsShelf.class, 1);
    apex = hunter.bench.upgrade("hunter", ApexPredator.class, 3);
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  private static EffectInstance effect(art.arcane.adapt.platform.value.Id type) {
    return EffectInstance.of(type, 600, 0);
  }

  private HunterMob dosed(double x, double z, EffectInstance... effects) {
    HunterMob mob = hunter.zombie(x, z);
    for (EffectInstance effect : effects) {
      mob.addEffect(effect);
    }
    return mob;
  }

  private ItemRef splash(EffectInstance... effects) {
    return BrewingHunterKit.potion(Potions.Type.SPLASH, effects);
  }

  private void throwAt(ItemRef potion, LivingRef... hit) {
    BrewingHunterKit.splash(hunter.bench, potion, new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 2.5D), hit);
    hunter.bench.advance(2);
  }

  private int stacks(HunterMob mob) {
    return apex.ramps.stacks(hunter.bench.player.uuid(), mob.uuid(), apex.getDecayMillis(), System.currentTimeMillis());
  }

  @Test
  void theFloorEqualsTheEffectCountAndEveryCreatureIsTrailed() {
    learn(1);
    HunterMob a = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob b = dosed(1.5D, 3.5D, effect(POISON), effect(WEAKNESS));

    throwAt(splash(effect(POISON), effect(WEAKNESS)), a, b);

    assertThat(stacks(b)).isEqualTo(2);
    hunter.hit(a, 1D);
    assertThat(stacks(a)).isGreaterThanOrEqualTo(2);
    assertThat(HunterKit.trailed(hunter.bench.player, a)).isTrue();
    assertThat(HunterKit.trailed(hunter.bench.player, b)).isTrue();
    assertThat(cues).hasSize(2);
  }

  @Test
  void effectsTheGameAppliesAfterTheSplashEventCount() {
    learn(1);
    HunterMob a = hunter.zombie(0.5D, 3.5D);
    HunterMob b = hunter.zombie(1.5D, 3.5D);
    ItemRef potion = splash(effect(POISON), effect(WEAKNESS));

    BrewingHunterKit.splash(hunter.bench, potion, new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 2.5D), a, b);
    for (HunterMob mob : List.of(a, b)) {
      mob.addEffect(effect(POISON));
      mob.addEffect(effect(WEAKNESS));
    }
    hunter.bench.advance(2);

    assertThat(stacks(b)).isEqualTo(2);
    hunter.hit(a, 1D);
    assertThat(stacks(a)).isGreaterThanOrEqualTo(2);
    assertThat(HunterKit.trailed(hunter.bench.player, a)).isTrue();
    assertThat(cues).hasSize(2);
  }

  @Test
  void effectsTheGameAppliesAfterTheCloudEventCount() {
    learn(1);
    HunterMob a = hunter.zombie(0.5D, 3.5D);
    HunterMob cloud = hunter.mob("area_effect_cloud", 0.5D, 2.5D);

    hunter.bench.adapt.post(new AreaEffectCloudApplyEvent(cloud, hunter.bench.player, null,
        List.of(effect(POISON), effect(WEAKNESS)), List.of(a)));
    a.addEffect(effect(POISON));
    a.addEffect(effect(WEAKNESS));
    hunter.bench.advance(2);

    assertThat(stacks(a)).isEqualTo(2);
  }

  @Test
  void aCreatureThatIsGoneDoesNotHoldBackTheOthers() {
    learn(1);
    HunterMob gone = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob a = dosed(1.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    gone.remove();

    throwAt(splash(effect(POISON), effect(WEAKNESS)), gone, a);

    assertThat(stacks(a)).isEqualTo(2);
    assertThat(cues).hasSize(1);
  }

  @Test
  void eachCreatureIsReadOnItsOwnThread() {
    learn(1);
    HunterMob a = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    hunter.bench.platform.scheduler().foreign(a);

    throwAt(splash(effect(POISON), effect(WEAKNESS)), a);

    assertThat(hunter.bench.platform.scheduler().entityTaskDelays(a)).containsExactly(1L);
    assertThat(stacks(a)).isEqualTo(2);
  }

  @Test
  void theFloorIsCappedAndTheLevelRaisesTheCap() {
    learn(1);
    EffectInstance[] four = {effect(POISON), effect(WEAKNESS), effect(SLOWNESS), effect(BLINDNESS)};
    HunterMob low = dosed(0.5D, 3.5D, four);
    throwAt(splash(four), low);
    assertThat(stacks(low)).isEqualTo(2);

    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob high = dosed(1.5D, 3.5D, four);
    throwAt(splash(four), high);
    assertThat(stacks(high)).isEqualTo(4);
  }

  @Test
  void theFloorHoldsWhenTheRampSwitchesBetweenDosedCreatures() {
    learn(1);
    HunterMob a = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob b = dosed(1.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob bystander = hunter.zombie(3.5D, 3.5D);
    throwAt(splash(effect(POISON), effect(WEAKNESS)), a, b);

    hunter.hit(bystander, 1D);
    hunter.hit(b, 1D);
    int onB = stacks(b);
    hunter.hit(a, 1D);

    assertThat(onB).isGreaterThanOrEqualTo(2);
    assertThat(stacks(a)).isGreaterThanOrEqualTo(2);
  }

  @Test
  void theFloorEndsWhenTheEffectsEnd() {
    learn(1);
    HunterMob a = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob bystander = hunter.zombie(3.5D, 3.5D);
    throwAt(splash(effect(POISON), effect(WEAKNESS)), a);

    a.removeEffect(POISON);
    a.removeEffect(WEAKNESS);
    hunter.tick(AbilitySlot.FIRST);
    hunter.hit(bystander, 1D);
    hunter.hit(a, 1D);

    assertThat(stacks(a)).isEqualTo(1);
  }

  @Test
  void aPlayerGetsHalfTheFloorRoundedDownAndNoTrail() {
    learn(3);
    EffectInstance[] four = {effect(POISON), effect(WEAKNESS), effect(SLOWNESS), effect(BLINDNESS)};
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 3.5D)));
    for (EffectInstance effect : four) {
      rival.addEffect(effect);
    }

    throwAt(splash(four), rival);

    assertThat(apex.ramps.stacks(hunter.bench.player.uuid(), rival.uuid(), apex.getDecayMillis(), System.currentTimeMillis()))
        .isEqualTo(2);
    assertThat(HunterKit.trailed(hunter.bench.player, rival)).isFalse();
  }

  @Test
  void aSingleEffectOnAPlayerRoundsTheFloorToNothing() {
    learn(1);
    FakePlayer rival = hunter.bench.world.add(new FakePlayer("Rival", new Loc(hunter.bench.world, 0.5D,
        SignatureBench.Y, 3.5D)));
    rival.addEffect(effect(POISON));

    throwAt(splash(effect(POISON)), rival);

    assertThat(cues).isEmpty();
  }

  @Test
  void aPotionAnotherHunterThrowsIsIgnored() {
    learn(3);
    HunterMob a = dosed(0.5D, 3.5D, effect(POISON), effect(WEAKNESS));
    HunterMob thrower = hunter.zombie(5.5D, 5.5D);
    FakeProjectile thrown = hunter.bench.world.add(new FakeProjectile(Potions.Type.SPLASH.material(),
        new Loc(hunter.bench.world, 0.5D, SignatureBench.Y, 3.5D)));
    thrown.setShooter(thrower);
    ItemRef potion = splash(effect(POISON), effect(WEAKNESS));
    thrown.setItem(potion);
    java.util.Map<LivingRef, Double> affected = new java.util.LinkedHashMap<>();
    affected.put(a, 1D);

    hunter.bench.adapt.post(new art.arcane.adapt.platform.event.entity.PotionSplashEvent((ProjectileRef) thrown, potion,
        art.arcane.adapt.content.mutation.pairs.brewing.Brews.effects(potion), affected));
    hunter.bench.advance(2);

    assertThat(stacks(a)).isZero();
    assertThat(HunterKit.trailed(hunter.bench.player, a)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void aProtectedPetIsNotDosed() {
    learn(1);
    HunterMob pet = hunter.pet(0.5D, 3.5D);
    pet.addEffect(effect(POISON));
    pet.addEffect(effect(WEAKNESS));

    throwAt(splash(effect(POISON), effect(WEAKNESS)), pet);

    assertThat(HunterKit.trailed(hunter.bench.player, pet)).isFalse();
    assertThat(cues).isEmpty();
  }

  @Test
  void aBeneficialSplashDosesNothing() {
    learn(1);
    HunterMob a = dosed(0.5D, 3.5D, EffectInstance.of(BrewingHunterKit.REGENERATION, 600, 0));

    throwAt(splash(EffectInstance.of(BrewingHunterKit.REGENERATION, 600, 0)), a);

    assertThat(cues).isEmpty();
    assertThat(HunterKit.trailed(hunter.bench.player, a)).isFalse();
  }
}
