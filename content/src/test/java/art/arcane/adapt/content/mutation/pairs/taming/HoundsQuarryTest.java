package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Hunter, first ability: pet bites start the blood trail. */
class HoundsQuarryTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHunter.class, "hunter", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aBiteThatLeavesTheMobBadlyWoundedStartsTheTrail() {
    pets.learn(1);
    StalkersTrail trail = pets.upgrade("hunter", StalkersTrail.class, 1);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    PetMob deer = pets.animal("cow", 3.5D, 0.5D);

    pets.bite(wolf, deer, 14D);

    assertThat(trail.wounds.isEmpty()).isFalse();
    assertThat(pets.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aLightBiteLeavesNoTrail() {
    pets.learn(1);
    StalkersTrail trail = pets.upgrade("hunter", StalkersTrail.class, 1);

    pets.bite(pets.wolf(1.5D, 0.5D), pets.animal("cow", 3.5D, 0.5D), 4D);

    assertThat(trail.wounds.isEmpty()).isTrue();
  }

  @Test
  void theTopLevelRollsTrophiesOnEveryPetKill() {
    pets.learn(3);
    pets.upgrade("hunter", StalkersTrail.class, 3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    int drops = 0;
    for (int i = 0; i < 20; i++) {
      EntityDeathEvent death = pets.kill(pets.animal("cow", 3.5D, 0.5D), wolf);
      drops += death.drops().size();
    }

    assertThat(drops).isPositive();
  }

  @Test
  void theTopLevelRollsTrophiesOnPetKillsCreditedToYou() {
    pets.learn(3);
    pets.upgrade("hunter", StalkersTrail.class, 3);
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    int drops = 0;
    for (int i = 0; i < 20; i++) {
      drops += pets.ownerCreditedKill(pets.animal("cow", 3.5D, 0.5D), wolf).drops().size();
    }
    for (ItemRef stack : pets.player.inventory().contents()) {
      drops += stack == null || stack.isEmpty() ? 0 : 1;
    }

    assertThat(drops).isPositive();
  }
}
