package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, second ability: riding over ripe crops reaps them. */
class ReapingRideTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void ripeWheatUnderYourMountIsReapedAndReplanted() {
    pets.learn(1);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    assertThat(pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 1)).isEqualTo(1);

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isZero();
  }

  @Test
  void youngWheatIsLeftToGrow() {
    pets.learn(3);
    pets.upgrade("herbalism", HarvestMoon.class, 1);
    PetMob horse = ride("horse");
    pets.bench.world.set(new BlockPos(0, 61, 0), FakeBlockState.of("wheat").with("age", "3"));

    assertThat(pets.handler(ReapingRide.class).reapUnder(pets.player, horse, 3)).isZero();

    assertThat(pets.bench.world.blockAt(0, 61, 0).state().age()).isEqualTo(3);
  }

  private PetMob ride(String type) {
    PetMob mount = pets.pet(type, 0.5D, 0.5D);
    mount.addPassenger(pets.player);
    return mount;
  }
}
