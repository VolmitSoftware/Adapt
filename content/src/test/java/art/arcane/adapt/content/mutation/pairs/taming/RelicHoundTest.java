package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Discovery, second ability: wolves dig up suspicious blocks. */
class RelicHoundTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillDiscovery.class, "discovery", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void anIdleWolfDigsUpSuspiciousSand() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("suspicious_sand"));
    Loc spot = new Loc(pets.bench.world, 5.5D, 61D, 0.5D);

    pets.handler(RelicHound.class).onTick();
    pets.bench.advance(1);
    assertThat(wolf.pathedTo()).isEqualTo(spot);
    wolf.moveTo(spot);
    pets.bench.advance(5);

    assertThat(pets.bench.world.blockAt(5, 60, 0).type()).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void plainSandIsLeftAlone() {
    pets.learn(3);
    pets.upgrade("taming", OneMind.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(5, 60, 0), FakeBlockState.of("sand"));

    pets.handler(RelicHound.class).onTick();
    pets.bench.advance(1);

    assertThat(wolf.pathedTo()).isNull();
  }
}
