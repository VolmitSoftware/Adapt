package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Herbalism, first ability: sitting pets tend the crops around them. */
class PastureWatchTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillHerbalism.class, "herbalism", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aSittingPetGrowsTheCropsAroundIt() {
    pets.learn(3);
    pets.upgrade("herbalism", Wildgrowth.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.platform.host().animals().setSitting(wolf, true);
    for (int x = -1; x <= 6; x++) {
      for (int z = -4; z <= 4; z++) {
        pets.bench.world.set(new BlockPos(x, 61, z), FakeBlockState.of("wheat").with("age", "0"));
      }
    }

    for (int pass = 0; pass < 5; pass++) {
      pets.handler(PastureWatch.class).onTick();
      pets.bench.advance(1);
    }

    int grown = 0;
    for (int x = -1; x <= 6; x++) {
      for (int z = -4; z <= 4; z++) {
        grown += pets.bench.world.blockAt(x, 61, z).state().age() > 0 ? 1 : 0;
      }
    }
    assertThat(grown).isPositive();
  }

  @Test
  void yourPetsDoNotTrampleFarmland() {
    pets.learn(1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(2, 60, 0), FakeBlockState.of("farmland"));

    assertThat(pets.bench.adapt.post(new EntityChangeBlockEvent(wolf, pets.bench.world.blockAt(2, 60, 0),
        FakeBlockState.of("dirt"))).isCancelled()).isTrue();
  }
}
