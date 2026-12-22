package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Herbalism, first ability: part of a pet's hit is paid from the owner's food, down to a floor of 7. */
class FullBelliesTest {
  private static final Id FIRE = Id.minecraft("on_fire");

  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  private void ready(int level) {
    pets.learn(level);
    pets.upgrade("herbalism", IronStomach.class, 1);
    fed(20, 10F);
  }

  private void fed(int food, float saturation) {
    pets.player.setFoodLevel(food);
    pets.player.setSaturation(saturation);
  }

  private double stored() {
    return pets.player.foodLevel() + pets.player.saturation();
  }

  private double bitten(PetMob wolf) {
    return pets.bite(pets.enemy("zombie", 3.5D, 0.5D), wolf, 10D).damage();
  }

  @Test
  void aPetHitIsPaidFromYourFoodAtLevelOne() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(bitten(wolf)).isCloseTo(6.5D, within(1.0E-9D));
    assertThat(stored()).isCloseTo(26.5D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelPaysMoreOfTheHit() {
    ready(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(bitten(wolf)).isCloseTo(3.5D, within(1.0E-9D));
    assertThat(stored()).isCloseTo(23.5D, within(1.0E-9D));
  }

  @Test
  void itStopsAtTheFoodFloorSoYouCanStillSprint() {
    ready(3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    fed(9, 0F);

    assertThat(bitten(wolf)).isCloseTo(8D, within(1.0E-9D));
    assertThat(stored()).isCloseTo(7D, within(1.0E-9D));
    assertThat(bitten(wolf)).isEqualTo(10D);
    assertThat(stored()).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void aPetBeyondTwentyFourBlocksIsNotCovered() {
    ready(1);
    PetMob far = pets.wolf(30.5D, 0.5D);
    PetMob near = pets.wolf(23.5D, 0.5D);

    assertThat(bitten(far)).isEqualTo(10D);
    assertThat(stored()).isEqualTo(30D);
    assertThat(bitten(near)).isCloseTo(6.5D, within(1.0E-9D));
  }

  @Test
  void fireTicksShareIronStomachsOnePerSecondCap() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    EntityDamageEvent first = burn(wolf);
    EntityDamageEvent second = burn(wolf);

    assertThat(first.damage()).isCloseTo(1.3D, within(1.0E-9D));
    assertThat(second.damage()).isEqualTo(2D);
  }

  @Test
  void anotherPlayersPetIsNotCovered() {
    ready(1);
    PlayerRef stranger = pets.bench.platform.player("Stranger", 5.5D, 61D, 5.5D);
    PetMob theirs = PetMob.animal(pets.bench.platform, Id.minecraft("wolf"), 1.5D, 0.5D);
    theirs.trait(EntityTrait.TAMEABLE);
    theirs.setTameOwner(stranger.uuid());

    assertThat(bitten(theirs)).isEqualTo(10D);
    assertThat(stored()).isEqualTo(30D);
  }

  @Test
  void withoutIronStomachNothingIsPaid() {
    pets.learn(1);
    fed(20, 10F);
    PetMob wolf = pets.wolf(1.5D, 0.5D);

    assertThat(bitten(wolf)).isEqualTo(10D);
    assertThat(stored()).isEqualTo(30D);
  }

  @Test
  void aCoveredHitSendsItsCueFromYourBellyToThePet() {
    ready(1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    try (TamingCueSpy cues = new TamingCueSpy()) {
      bitten(wolf);

      assertThat(cues.named("full_bellies")).hasSize(1);
      assertThat(cues.named("full_bellies").getFirst().args().vector("from", null)).isNotNull();
    }
  }

  private EntityDamageEvent burn(PetMob wolf) {
    return pets.bench.adapt.post(new EntityDamageEvent(wolf, DamageCause.FIRE_TICK, FIRE, 2D, FinalDamage.IDENTITY));
  }
}
