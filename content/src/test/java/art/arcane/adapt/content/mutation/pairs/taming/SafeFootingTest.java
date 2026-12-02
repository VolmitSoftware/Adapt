package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Taming leading Architect, first ability: tinted glass catches falling pets. */
class SafeFootingTest {
  @TempDir
  Path data;

  private PetBench pets;

  @BeforeEach
  void start() {
    pets = new PetBench(data, SkillArchitect.class, "architect", AbilitySlot.FIRST);
  }

  @AfterEach
  void stop() {
    pets.close();
  }

  @Test
  void aPetFallingFarIsCaughtOnGlass() {
    pets.learn(1);
    pets.upgrade("architect", Skyhook.class, 1);
    PetMob wolf = falling(7F);

    pets.handler(SafeFooting.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.bench.world.blockAt(1, 49, 0).type()).isEqualTo(Id.minecraft("tinted_glass"));
    assertThat(wolf.fallDistance()).isZero();
  }

  @Test
  void aShortFallIsLeftAlone() {
    pets.learn(1);
    pets.upgrade("architect", Skyhook.class, 1);
    falling(3F);

    pets.handler(SafeFooting.class).onTick();
    pets.bench.advance(2);

    assertThat(pets.bench.world.blockAt(1, 49, 0).type()).isNotEqualTo(Id.minecraft("tinted_glass"));
  }

  @Test
  void theCatchCannotBeMinedForItsGlass() {
    pets.learn(1);
    pets.upgrade("architect", Skyhook.class, 1);
    falling(7F);
    pets.handler(SafeFooting.class).onTick();
    pets.bench.advance(2);

    BlockBreakEvent mined = pets.bench.breakBlock(pets.bench.world.blockAt(1, 49, 0));

    assertThat(mined.isCancelled()).isTrue();
  }

  @Test
  void aCatchLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    pets.learn(1);
    pets.upgrade("architect", Skyhook.class, 1);
    falling(7F);
    pets.handler(SafeFooting.class).onTick();
    pets.bench.advance(2);
    assertThat(pets.bench.world.blockAt(1, 49, 0).type()).isEqualTo(Id.minecraft("tinted_glass"));

    pets.bench.adapt.post(new ChunkEvent(pets.bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    pets.bench.advance(2);

    assertThat(pets.bench.world.blockAt(1, 49, 0).type()).isNotEqualTo(Id.minecraft("tinted_glass"));
  }

  private PetMob falling(float distance) {
    PetMob wolf = pets.wolf(1.5D, 0.5D);
    wolf.moveTo(new Loc(pets.bench.world, 1.5D, 50D, 0.5D));
    pets.player.moveTo(new Loc(pets.bench.world, 0.5D, 52D, 0.5D));
    wolf.setOnGround(false);
    wolf.setFallDistance(distance);
    wolf.setVelocity(new Vec3(0D, -0.5D, 0D));
    return wolf;
  }
}
