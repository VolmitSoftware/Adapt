package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, third ability: a meal heals the pets near you and gives them Strength and Speed. */
class FedForWarTest {
  private static final Id STRENGTH = Id.minecraft("strength");
  private static final Id SPEED = Id.minecraft("speed");

  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void eat(String food) {
    pets.bench.adapt.post(new PlayerItemConsumeEvent(pets.player, FakeItem.of(food), Hand.MAIN_HAND, null));
  }

  private PetMob hurtWolf(double x) {
    PetMob wolf = pets.wolf(x, 0.5D);
    wolf.setHealth(5D);
    return wolf;
  }

  private static long count(PetMob pet, Id type) {
    return pet.effects().stream().filter((EffectInstance effect) -> effect.type().equals(type)).count();
  }

  @Test
  void aMealHealsEachPetByTwiceTheHungerValueAndBuffsIt() {
    pets.learn(1);
    PetMob wolf = hurtWolf(1.5D);
    PetMob other = hurtWolf(10.5D);

    eat("bread");

    assertThat(wolf.health()).isEqualTo(15D);
    assertThat(other.health()).isEqualTo(15D);
    assertThat(wolf.effect(STRENGTH).amplifier()).isEqualTo(0);
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo(400);
    assertThat(wolf.effect(SPEED).amplifier()).isEqualTo(0);
    assertThat(wolf.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void aHigherLevelGivesStrengthTwoForLonger() {
    pets.learn(2);
    PetMob wolf = hurtWolf(1.5D);

    eat("cooked_beef");

    assertThat(wolf.health()).isEqualTo(20D);
    assertThat(wolf.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo(600);
    assertThat(wolf.effect(SPEED).amplifier()).isEqualTo(0);
  }

  @Test
  void levelThreeLastsLongest() {
    pets.learn(3);
    PetMob wolf = hurtWolf(1.5D);

    eat("apple");

    assertThat(wolf.effect(STRENGTH).amplifier()).isEqualTo(1);
    assertThat(wolf.effect(SPEED).durationTicks()).isEqualTo(900);
  }

  @Test
  void aMealRefreshesAnEffectInsteadOfStackingIt() {
    pets.learn(1);
    PetMob wolf = hurtWolf(1.5D);
    wolf.addEffect(EffectInstance.of(STRENGTH, 50, 0));

    eat("bread");

    assertThat(count(wolf, STRENGTH)).isEqualTo(1L);
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo(400);
    assertThat(wolf.effect(STRENGTH).amplifier()).isEqualTo(0);
  }

  @Test
  void aStrongerEffectAlreadyOnThePetStays() {
    pets.learn(1);
    PetMob wolf = hurtWolf(1.5D);
    wolf.addEffect(EffectInstance.of(STRENGTH, 50, 3));

    eat("bread");

    assertThat(wolf.effect(STRENGTH).amplifier()).isEqualTo(3);
    assertThat(wolf.effect(STRENGTH).durationTicks()).isEqualTo(50);
  }

  @Test
  void aPetFedAMomentAgoWaitsForItsGap() {
    pets.learn(1);
    PetMob wolf = hurtWolf(1.5D);
    eat("bread");
    wolf.setHealth(5D);

    eat("bread");

    assertThat(wolf.health()).isEqualTo(5D);
  }

  @Test
  void petsBeyondTwentyFourBlocksAndNonFoodGetNothing() {
    pets.learn(1);
    PetMob far = hurtWolf(40.5D);
    PetMob near = hurtWolf(1.5D);

    eat("diamond");
    assertThat(near.health()).isEqualTo(5D);

    eat("bread");
    assertThat(far.health()).isEqualTo(5D);
    assertThat(far.effects()).isEmpty();
    assertThat(near.health()).isEqualTo(15D);
  }

  @Test
  void anotherPlayersPetIsNotFed() {
    pets.learn(1);
    PlayerRef stranger = pets.bench.platform.player("Stranger", 5.5D, 61D, 5.5D);
    PetMob theirs = PetMob.animal(pets.bench.platform, Id.minecraft("wolf"), 1.5D, 0.5D);
    theirs.trait(EntityTrait.TAMEABLE);
    theirs.setTameOwner(stranger.uuid());
    theirs.setHealth(5D);

    eat("bread");

    assertThat(theirs.health()).isEqualTo(5D);
    assertThat(theirs.effects()).isEmpty();
  }

  @Test
  void withoutTheMutationNothingHappens() {
    pets.mutateOnly();
    PetMob wolf = hurtWolf(1.5D);

    eat("bread");

    assertThat(wolf.health()).isEqualTo(5D);
  }

  @Test
  void eachFedPetGetsItsOwnCueWithTheFood() {
    pets.learn(1);
    hurtWolf(1.5D);
    hurtWolf(2.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      eat("bread");

      assertThat(cues.named("fed_for_war")).hasSize(2).allSatisfy((TamingCueSpy.Sent sent) -> {
        assertThat(sent.args().id("item", null)).isEqualTo(Id.minecraft("bread"));
        assertThat(sent.args().vector("from", null)).isNotNull();
      });
    }
  }
}
