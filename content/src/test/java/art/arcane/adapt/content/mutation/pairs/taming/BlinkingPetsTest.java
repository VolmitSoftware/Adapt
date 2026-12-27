package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Taming leading Rift, first ability: lagging pets blink after you. */
class BlinkingPetsTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillRift.class, "rift", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aLaggingPetBlinksTowardYou() {
    pets.learn(1);
    pets.upgrade("rift", PhaseStep.class, 1);
    floor();
    PetMob wolf = pets.wolf(20.5D, 0.5D);

    pets.handler(BlinkingPets.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.location().x()).isCloseTo(14.5D, within(1.0E-6D));
    assertThat(wolf.hasEffect(Id.minecraft("resistance"))).isTrue();
  }

  @Test
  void aPetLaggingInsideVanillaTeleportRangeBlinks() {
    pets.learn(1);
    pets.upgrade("rift", PhaseStep.class, 1);
    floor();
    PetMob wolf = pets.wolf(10.5D, 0.5D);

    pets.handler(BlinkingPets.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.location().x()).isLessThan(10.5D);
  }

  @Test
  void aPetBesideYouStays() {
    pets.learn(3);
    pets.upgrade("rift", PhaseStep.class, 1);
    floor();
    PetMob wolf = pets.wolf(4.5D, 0.5D);

    pets.handler(BlinkingPets.class).onTick();
    pets.bench.advance(2);

    assertThat(wolf.location().x()).isEqualTo(4.5D);
  }

  @Test
  void aBlinkShowsWhereThePetLeftAndWhereItLanded() {
    pets.learn(1);
    pets.upgrade("rift", PhaseStep.class, 1);
    floor();
    pets.wolf(20.5D, 0.5D);

    pets.handler(BlinkingPets.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.portalsAt(20.5D, 0.5D)).isPositive();
    assertThat(pets.portalsAt(17.5D, 0.5D)).as("the way between").isPositive();
    assertThat(pets.portalsAt(14.5D, 0.5D)).isPositive();
    assertThat(pets.player.heardSounds()).contains(Sounds.ENTITY_ENDERMAN_TELEPORT);
  }

  private void floor() {
    for (int x = -2; x <= 24; x++) {
      pets.bench.world.set(new BlockPos(x, 60, 0), FakeBlockState.of("stone"));
    }
  }
}
