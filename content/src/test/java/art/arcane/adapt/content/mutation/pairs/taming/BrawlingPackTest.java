package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import static org.assertj.core.api.Assertions.within;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Unarmed, first ability: pet bites press pressure points and build combos. */
class BrawlingPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillUnarmed.class, "unarmed", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void fromLevelTwoBitesPressAPressurePoint() {
    pets.learn(2);
    pets.upgrade("unarmed", UnbrokenCombo.class, 1);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void atTheTopLevelEachPetBuildsACombo() {
    pets.learn(3);
    pets.upgrade("unarmed", UnbrokenCombo.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(wolf, zombie, 5D);
    double second = pets.bite(wolf, zombie, 5D).damage();

    assertThat(second).isCloseTo(5.4D, within(1.0E-9D));
  }

  @Test
  void withoutTheUnarmedUpgradeBitesStayPlain() {
    pets.learn(3);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);

    pets.bite(pets.wolf(1.5D, 0.5D), zombie, 2D);

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
