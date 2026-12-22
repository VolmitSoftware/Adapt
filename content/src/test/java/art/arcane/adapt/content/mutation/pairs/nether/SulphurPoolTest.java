package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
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
import static org.assertj.core.api.Assertions.within;

class SulphurPoolTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id HARMING = Id.minecraft("instant_damage");
  private static final Id HEALING = Id.minecraft("instant_health");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final double X = 10.5D;

  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillBrewing.class, "brewing");
    nether.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    nether.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    nether.bench.platform.host().effect(HARMING, EffectCategory.HARMFUL, true);
    nether.bench.platform.host().effect(HEALING, EffectCategory.BENEFICIAL, true);
    nether.bench.platform.host().effect(FIRE_RESISTANCE, EffectCategory.BENEFICIAL, false);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aCreatureWalkingInAfterTheSplashIsDosedAtFullLengthAndSeared() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    nether.bench.advance(10);
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(20);

    assertThat(zombie.effect(POISON).durationTicks()).isGreaterThanOrEqualTo(380);
    assertThat(zombie.damageTaken()).isGreaterThan(0D);
  }

  @Test
  void aCreatureTheSplashHitIsNotDosedAgain() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 1D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of(zombie, 1D));
    nether.bench.advance(40);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void aCreatureIsDosedOnlyOncePerPatch() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(20);
    zombie.removeEffect(POISON);
    zombie.moveTo(at(X + 12D));
    nether.bench.advance(20);
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(20);

    assertThat(zombie.hasEffect(POISON)).isFalse();
  }

  @Test
  void instantDamageAndInstantHealthAreNeverAppliedByThePatch() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(HARMING, 1, 1)), Map.of());
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(20);

    assertThat(zombie.hasEffect(HARMING)).isFalse();
    assertThat(zombie.damageTaken()).isLessThan(6D);
    nether.bench.player.moveTo(at(X + 12D));
    nether.bench.player.setHealth(5D);
    splash(List.of(EffectInstance.of(HEALING, 1, 1), EffectInstance.of(SPEED, 200, 0)), Map.of());
    nether.bench.player.moveTo(at(X + 1D));
    nether.bench.advance(20);

    assertThat(nether.bench.player.health()).isCloseTo(5D, within(1.0E-9D));
    assertThat(nether.bench.player.hasEffect(SPEED)).isTrue();
  }

  @Test
  void aHelpfulPatchGivesTheThrowerFireResistanceOnEntering() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    nether.bench.player.moveTo(at(X + 12D));

    splash(List.of(EffectInstance.of(SPEED, 200, 0)), Map.of());
    nether.bench.player.moveTo(at(X + 1D));
    nether.bench.advance(20);

    assertThat(nether.bench.player.hasEffect(FIRE_RESISTANCE)).isTrue();
    assertThat(nether.bench.player.hasEffect(SPEED)).isTrue();
  }

  @Test
  void aHelpfulPatchBurnsNobody() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(SPEED, 200, 0)), Map.of());
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(40);

    assertThat(zombie.damageTaken()).isZero();
    assertThat(zombie.hasEffect(SPEED)).isFalse();
  }

  @Test
  void aNewThrowReplacesTheOldPatch() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 1D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    splashAt(X + 30D, List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    nether.bench.advance(40);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theSearStopsWhenTheCreatureLeaves() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    zombie.moveTo(at(X + 1D));
    nether.bench.advance(20);
    zombie.moveTo(at(X + 12D));
    nether.bench.advance(10);
    double taken = zombie.damageTaken();
    nether.bench.advance(30);

    assertThat(taken).isGreaterThan(0D);
    assertThat(zombie.damageTaken()).isCloseTo(taken, within(1.0E-9D));
  }

  @Test
  void theSearGrowsWithTheLevel() {
    nether.learn(AbilitySlot.FIRST, 3, SulphurPool.class);
    FakeLiving zombie = nether.zombie(X + 1D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    nether.bench.advance(20);

    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aPassiveCreatureIsNeitherSearedNorDosed() {
    nether.learn(AbilitySlot.FIRST, 1, SulphurPool.class);
    FakeLiving cow = nether.mob("cow", X + 12D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    cow.moveTo(at(X + 1D));
    nether.bench.advance(40);

    assertThat(cow.damageTaken()).isZero();
    assertThat(cow.hasEffect(POISON)).isFalse();
  }

  @Test
  void aPlayerWithoutTheMutationLeavesNoPatch() {
    nether.mutateOnly();
    FakeLiving zombie = nether.zombie(X + 1D, 0.5D);

    splash(List.of(EffectInstance.of(POISON, 400, 0)), Map.of());
    nether.bench.advance(40);

    assertThat(zombie.damageTaken()).isZero();
  }

  private Loc at(double x) {
    return new Loc(nether.bench.world, x, SignatureBench.Y, 0.5D);
  }

  private void splash(List<EffectInstance> effects, Map<? extends LivingRef, Double> affected) {
    splashAt(X, effects, affected);
  }

  private void splashAt(double x, List<EffectInstance> effects, Map<? extends LivingRef, Double> affected) {
    FakeProjectile potion = nether.bench.world.add(new FakeProjectile(Id.minecraft("splash_potion"), at(x)));
    potion.setShooter(nether.bench.player);
    ItemRef item = FakeItem.of("splash_potion");
    nether.bench.adapt.post(new PotionSplashEvent(potion, item, effects, new LinkedHashMap<LivingRef, Double>(affected)));
  }
}
