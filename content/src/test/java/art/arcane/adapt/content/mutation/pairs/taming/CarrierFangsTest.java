package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.brewing.EffectOwners;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Brewing, third ability: a pet's bite spreads your harmful effects on the bitten creature to the ones around it. */
class CarrierFangsTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id SLOWNESS = Id.minecraft("slowness");

  @TempDir
  Path data;

  private PetBench pets;
  private Clock clock;
  private PetMob wolf;
  private PetMob bitten;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillBrewing.class, "brewing", AbilitySlot.THIRD);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(pets.bench.adapt.core(), "systemClock", clock);
    pets.bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    pets.bench.platform.host().effect(SLOWNESS, EffectCategory.HARMFUL, false);
    pets.bench.platform.host().potion(Id.minecraft("poison"), EffectInstance.of(POISON, 900, 0));
    wolf = pets.wolf(1.5D, 0.5D);
    bitten = pets.enemy("zombie", 3.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void learn(int level) {
    pets.learn(level);
    pets.upgrade("brewing", WitchsShelf.class, 1);
  }

  private void dose(PetMob creature, Id effect, int ticks, int amplifier, UUID owner) {
    creature.addEffect(EffectInstance.of(effect, ticks, amplifier));
    if (owner != null) {
      EffectOwners.record(creature, effect, owner, 0);
    }
  }

  private List<PetMob> crowd(int size) {
    List<PetMob> crowd = new java.util.ArrayList<>();
    for (int i = 0; i < size; i++) {
      crowd.add(pets.enemy("zombie", 3.5D + (i % 3) * 0.5D, 1.5D + i * 0.4D));
    }
    return crowd;
  }

  private static long infected(List<PetMob> crowd, Id effect) {
    return crowd.stream().filter((PetMob mob) -> mob.hasEffect(effect)).count();
  }

  @Test
  void aBiteSpreadsYourEffectAtTheSameAmplifierAndRemainingLength() {
    learn(1);
    dose(bitten, POISON, 150, 1, pets.player.uuid());
    List<PetMob> crowd = crowd(1);

    pets.bite(wolf, bitten, 2D);

    EffectInstance caught = crowd.getFirst().effect(POISON);
    assertThat(caught.amplifier()).isEqualTo(1);
    assertThat(caught.durationTicks()).isEqualTo(150);
    assertThat(EffectOwners.owner(crowd.getFirst(), POISON)).isEqualTo(pets.player.uuid());
    assertThat(EffectOwners.chain(crowd.getFirst(), POISON)).isEqualTo(1);
  }

  @Test
  void aBiteReachesAtMostTwoCreaturesAtLevelOne() {
    learn(1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    List<PetMob> crowd = crowd(5);

    pets.bite(wolf, bitten, 2D);

    assertThat(infected(crowd, POISON)).isEqualTo(2);
  }

  @Test
  void theTopLevelReachesFourCreatures() {
    learn(3);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    List<PetMob> crowd = crowd(6);

    pets.bite(wolf, bitten, 2D);

    assertThat(infected(crowd, POISON)).isEqualTo(4);
  }

  @Test
  void everyOfYourEffectsOnTheBittenCreatureSpreads() {
    learn(1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    dose(bitten, SLOWNESS, 100, 2, pets.player.uuid());
    List<PetMob> crowd = crowd(1);

    pets.bite(wolf, bitten, 2D);

    assertThat(crowd.getFirst().effect(POISON).durationTicks()).isEqualTo(150);
    assertThat(crowd.getFirst().effect(SLOWNESS).amplifier()).isEqualTo(2);
  }

  @Test
  void anEffectYouDidNotApplyDoesNotSpread() {
    learn(1);
    dose(bitten, POISON, 150, 0, UUID.randomUUID());
    dose(bitten, SLOWNESS, 150, 0, null);
    List<PetMob> crowd = crowd(2);

    pets.bite(wolf, bitten, 2D);

    assertThat(infected(crowd, POISON)).isZero();
    assertThat(infected(crowd, SLOWNESS)).isZero();
  }

  @Test
  void playersPetsAndAnimalsAreNeverInfected() {
    learn(1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    PetMob otherPet = pets.pet("wolf", 4D, 1D);
    PetMob cow = pets.animal("cow", 4D, 0D);
    FakePlayer bystander = pets.bench.platform.player("Bystander", 3.5D, 61D, 1.5D);

    pets.bite(wolf, bitten, 2D);

    assertThat(otherPet.hasEffect(POISON)).isFalse();
    assertThat(cow.hasEffect(POISON)).isFalse();
    assertThat(bystander.hasEffect(POISON)).isFalse();
  }

  @Test
  void aCreatureBeyondTheSpreadRadiusIsSpared() {
    learn(3);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    PetMob far = pets.enemy("zombie", 9.5D, 0.5D);

    pets.bite(wolf, bitten, 2D);

    assertThat(far.hasEffect(POISON)).isFalse();
  }

  @Test
  void aCreatureCatchesTheSameEffectOnceInTheWindow() {
    learn(1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    List<PetMob> crowd = crowd(1);
    pets.bite(wolf, bitten, 2D);
    crowd.getFirst().removeEffect(POISON);

    pets.bite(wolf, bitten, 2D);
    assertThat(crowd.getFirst().hasEffect(POISON)).as("inside the window").isFalse();

    clock.advance(10_001L);
    pets.bite(wolf, bitten, 2D);
    assertThat(crowd.getFirst().hasEffect(POISON)).as("after the window").isTrue();
  }

  @Test
  void anEffectCaughtBySpreadDoesNotSpreadAgainFromBitesInTheWindow() {
    learn(3);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    PetMob first = pets.enemy("zombie", 3.5D, 2.0D);
    pets.bite(wolf, bitten, 2D);
    assertThat(first.hasEffect(POISON)).isTrue();
    PetMob late = pets.enemy("zombie", 3.5D, 3.5D);

    pets.bite(wolf, first, 2D);
    assertThat(late.hasEffect(POISON)).isFalse();

    clock.advance(10_001L);
    pets.bite(wolf, first, 2D);
    assertThat(late.hasEffect(POISON)).isTrue();
  }

  @Test
  void aDosedBitesEffectSpreadsToo() {
    learn(1);
    pets.bench.kit.learn("taming", "brewing", AbilitySlot.FIRST, 1);
    FakeItem bottle = FakeItem.of("potion");
    bottle.setPotionContents(PotionContents.of(Id.minecraft("poison")));
    pets.player.holding(bottle);
    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, Hand.MAIN_HAND, new Vec3(0D, 0D, 0D)));
    List<PetMob> crowd = crowd(1);

    pets.bite(wolf, bitten, 2D);
    assertThat(bitten.hasEffect(POISON)).isTrue();

    assertThat(crowd.getFirst().hasEffect(POISON)).isTrue();
  }

  @Test
  void aBiteWithNothingToSpreadSendsNoCue() {
    learn(1);
    crowd(2);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.bite(wolf, bitten, 2D);

      assertThat(cues.named("carrier_fangs")).isEmpty();
    }
  }

  @Test
  void eachInfectionDrawsAThreadToItsTargetWithOneSound() {
    learn(1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    crowd(3);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      pets.bite(wolf, bitten, 2D);

      List<TamingCueSpy.Sent> threads = cues.named("carrier_fangs");
      assertThat(threads).hasSize(2);
      assertThat(threads.stream().filter((TamingCueSpy.Sent sent) -> sent.args().flag("sound")).count()).isEqualTo(1);
      assertThat(threads.getFirst().args().vector("to", Vec3.ZERO)).isNotEqualTo(Vec3.ZERO);
    }
  }

  @Test
  void withoutTheMutationLevelNothingSpreads() {
    pets.mutateOnly();
    pets.upgrade("brewing", WitchsShelf.class, 1);
    dose(bitten, POISON, 150, 0, pets.player.uuid());
    List<PetMob> crowd = crowd(2);

    pets.bite(wolf, bitten, 2D);

    assertThat(infected(crowd, POISON)).isZero();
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
