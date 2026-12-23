package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Gravekeeper;
import art.arcane.adapt.content.adaptation.taming.upgraded.OneMind;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
  void theWolfYouReleaseDigsBeforeTheNextScanEvenWhenAnotherWolfIsCloser() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("excavation", Gravekeeper.class, 1);
    PetMob closer = pets.wolf(1.5D, 0.5D);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 60, 0), FakeBlockState.of("gravel"));
    pets.bench.platform.host().animals().setSitting(wolf, true);

    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, Hand.MAIN_HAND, null));
    pets.bench.advance(2);
    assertThat(closer.pathedTo()).isNull();
    assertThat(wolf.pathedTo()).isNull();

    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, Hand.MAIN_HAND, null));
    pets.bench.platform.host().animals().setSitting(wolf, false);
    pets.bench.advance(2);
    assertThat(wolf.pathedTo()).isEqualTo(new Loc(pets.bench.world, 3.5D, 61D, 0.5D));
    assertThat(closer.pathedTo()).isNull();
  }

  @Test
  void aReleasedWolfThatTakesAFewTicksToRiseStillDigsAtOnce() {
    pets.learn(1);
    pets.upgrade("taming", OneMind.class, 1);
    pets.upgrade("excavation", Gravekeeper.class, 1);
    PetMob wolf = pets.wolf(2.5D, 0.5D);
    pets.bench.world.set(new BlockPos(3, 60, 0), FakeBlockState.of("gravel"));
    pets.bench.platform.host().animals().setSitting(wolf, true);

    pets.bench.adapt.post(new PlayerInteractEntityEvent(pets.player, wolf, Hand.MAIN_HAND, null));
    pets.bench.advance(4);
    pets.bench.platform.host().animals().setSitting(wolf, false);
    pets.bench.advance(2);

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
