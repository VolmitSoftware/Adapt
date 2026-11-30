package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Agility, third ability: a pet kill gives you speed and a dash. */
class KillRushTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillAgility.class, "agility", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsKillGivesYouSpeed() {
    pets.learn(1);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(pets.player.hasEffect(Id.minecraft("speed"))).isTrue();
    assertThat(pets.player.effect(Id.minecraft("speed")).amplifier()).isZero();
  }

  @Test
  void theTopLevelGivesSpeedTwo() {
    pets.learn(3);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(pets.player.effect(Id.minecraft("speed")).amplifier()).isEqualTo(1);
  }

  @Test
  void aKillByAStrayWolfDoesNothing() {
    pets.learn(3);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.animal("wolf", 1.5D, 0.5D));

    assertThat(pets.player.hasEffect(Id.minecraft("speed"))).isFalse();
  }
}
