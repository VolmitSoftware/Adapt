package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Excavation, first ability: wolves dig up treasure. */
class TruffleHoundTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillExcavation.class, "excavation", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anIdleWolfDigsUpAFind() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("excavation", Gravekeeper.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 60, 0), FakeBlockState.of("gravel"));

    pets.handler(TruffleHound.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isEqualTo(new Loc(pets.bench.world, 3.5D, 61D, 0.5D));
  }

  @Test
  void stoneIsNotDug() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("excavation", Gravekeeper.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 60, 0), FakeBlockState.of("stone"));

    pets.handler(TruffleHound.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }
}
