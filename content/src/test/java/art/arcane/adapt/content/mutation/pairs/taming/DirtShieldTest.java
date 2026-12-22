package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.BloodBond;
import art.arcane.adapt.content.skill.SkillExcavation;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Excavation, third ability: the intercepting pet kicks a clod back. */
class DirtShieldTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillExcavation.class, "excavation", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void theInterceptingPetHitsTheShooter() {
    pets.learn(1);
    pets.upgrade("taming", BloodBond.class, 1);
    pets.wolf(1.5D, 0.5D);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    pets.intercept(skeleton);

    assertThat(skeleton.health()).isEqualTo(18D);
  }

  @Test
  void withoutAPetNearNothingIsSentBack() {
    pets.learn(3);
    pets.upgrade("taming", BloodBond.class, 1);
    PetMob skeleton = pets.enemy("skeleton", 8.5D, 0.5D);

    pets.intercept(skeleton);

    assertThat(skeleton.health()).isEqualTo(20D);
  }
}
