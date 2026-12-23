package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.adaptation.taming.VanillaRegeneration;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.event.entity.EntityDismountEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Seaborne, first ability: mounts swim and pets breathe. */
class SeaLegsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillSeaborne.class, "seaborne", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void yourHorseKeepsYouOnInDeepWater() {
    pets.learn(1);
    PetMob horse = ride("horse");
    horse.setInWater(true);

    EntityDismountEvent thrown = pets.bench.adapt.post(new EntityDismountEvent(pets.player, horse, true));

    assertThat(thrown.isCancelled()).isTrue();
  }

  @Test
  void fromLevelTwoPetsBreatheUnderwater() {
    pets.learn(2);
    pets.upgrade("seaborne", Leviathan.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    wolf.setInWater(true);
    wolf.setRemainingAir(0);

    pets.handler(SeaLegs.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.remainingAir()).isEqualTo(wolf.maximumAir());
  }

  @Test
  void atLevelThreePetsInWaterHealAtTheRateOfRegenerationOne() {
    pets.learn(3);
    pets.upgrade("seaborne", Leviathan.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    wolf.setInWater(true);
    SeaLegs legs = pets.handler(SeaLegs.class);

    int healed = 0;
    for (int tick = 0; tick < 500; tick++) {
      if (tick % 10 == 0) {
        legs.onTick();
      }
      healed += VanillaRegeneration.tick(wolf) ? 1 : 0;
    }

    assertThat(healed).isBetween(9, 11);
  }

  @Test
  void onLandYouCanStepOff() {
    pets.learn(3);
    PetMob horse = ride("horse");

    assertThat(pets.bench.adapt.post(new EntityDismountEvent(pets.player, horse, true)).isCancelled()).isFalse();
  }

  private PetMob ride(String type) {
    PetMob mount = pets.pet(type, 0.5D, 0.5D);
    mount.addPassenger(pets.player);
    return mount;
  }
}
