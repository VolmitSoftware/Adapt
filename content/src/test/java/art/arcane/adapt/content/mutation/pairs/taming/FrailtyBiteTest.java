package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Tragoul, third ability: pet bites weaken their targets. */
class FrailtyBiteTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillTragOul.class, "tragoul", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theFirstBiteCursesAndTheNextRestoresTheInjuredPet() {
    pets.learn(3);
    pets.original("tragoul", TragoulCurseOfFrailty.class, 1);
    PetMob target = pets.enemy("zombie", 3.5D, 0.5D);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.setHealth(5D);

    pets.bite(wolf, target, 2D);
    assertThat(wolf.health()).isEqualTo(5D);
    pets.bite(wolf, target, 2D);
    assertThat(wolf.health()).isEqualTo(9D);
  }

  @Test
  void aBiteWeakensTheTarget() {
    pets.learn(1);
    pets.original("tragoul", TragoulCurseOfFrailty.class, 1);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.effect(Id.minecraft("weakness")).durationTicks()).isEqualTo(40);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void theTopLevelSlowsToo() {
    pets.learn(3);
    pets.original("tragoul", TragoulCurseOfFrailty.class, 1);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void withoutTheAbilityNothingHappens() {
    pets.mutateOnly();
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("weakness"))).isFalse();
  }
}
