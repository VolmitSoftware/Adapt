package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Seaborne, third ability: pet kills in water give you sea effects. */
class DrownedGloryTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSeaborne.class, "seaborne", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetsKillInWaterGivesDolphinsGraceAndConduitPower() {
    pets.learn(1);
    PetMob drowned = pets.enemy("drowned", 3.5D, 0.5D);
    drowned.setInWater(true);

    pets.kill(drowned, pets.wolf(1.5D, 0.5D));

    assertThat(pets.player.effect(Id.minecraft("dolphins_grace")).durationTicks()).isEqualTo(100);
    assertThat(pets.player.hasEffect(Id.minecraft("conduit_power"))).isTrue();
  }

  @Test
  void theTopLevelLastsTwelveSeconds() {
    pets.learn(3);
    PetMob drowned = pets.enemy("drowned", 3.5D, 0.5D);
    drowned.setInWater(true);

    pets.kill(drowned, pets.wolf(1.5D, 0.5D));

    assertThat(pets.player.effect(Id.minecraft("conduit_power")).durationTicks()).isEqualTo(240);
  }

  @Test
  void aKillOnLandGivesNothing() {
    pets.learn(3);
    pets.kill(pets.enemy("zombie", 3.5D, 0.5D), pets.wolf(1.5D, 0.5D));

    assertThat(pets.player.hasEffect(Id.minecraft("dolphins_grace"))).isFalse();
  }
}
