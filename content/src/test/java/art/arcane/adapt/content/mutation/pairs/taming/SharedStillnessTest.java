package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Unarmed, second ability: pets share your meditation. */
class SharedStillnessTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillUnarmed.class, "unarmed", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void whileYouMeditateYourPetsGainAbsorption() {
    pets.learn(1);
    pets.original("unarmed", UnarmedMeditation.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.player.setSneaking(true);
    pets.player.setAbsorption(8D);

    pets.handler(SharedStillness.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.effect(Id.minecraft("absorption")).amplifier()).isZero();
  }

  @Test
  void standingUpSharesNothing() {
    pets.learn(3);
    pets.original("unarmed", UnarmedMeditation.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.player.setAbsorption(8D);

    pets.handler(SharedStillness.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.hasEffect(Id.minecraft("absorption"))).isFalse();
  }
}
