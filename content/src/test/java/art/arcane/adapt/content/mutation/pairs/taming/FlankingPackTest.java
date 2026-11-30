package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Stealth, first ability: pet bites open the target to an Assassinate hit. */
class FlankingPackTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillStealth.class, "stealth", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBiteOpensTheTargetForYou() {
    pets.learn(1);
    pets.upgrade("stealth", DeathMark.class, 1);

    pets.bite(pets.wolf(1.5D, 0.5D), pets.enemy("zombie", 3.5D, 0.5D), 2D);

    assertThat(pets.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theSameMobIsOnlyFlankedOncePerGap() {
    pets.learn(3);
    pets.upgrade("stealth", DeathMark.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob zombie = pets.enemy("zombie", 3.5D, 0.5D);
    pets.bite(wolf, zombie, 2D);
    pets.bench.advance(10);
    int heard = pets.player.heardSounds().size();

    pets.bite(wolf, zombie, 2D);
    pets.bench.advance(10);

    assertThat(pets.player.heardSounds()).hasSize(heard);
  }

  @Test
  void withoutDeathMarkNothingOpens() {
    pets.learn(3);

    pets.bite(pets.wolf(1.5D, 0.5D), pets.enemy("zombie", 3.5D, 0.5D), 2D);

    assertThat(pets.player.heardSounds()).isEmpty();
  }
}
