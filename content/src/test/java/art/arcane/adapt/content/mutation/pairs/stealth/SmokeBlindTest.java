package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, first ability: Smoke Blind raises a short-lived ring of tinted glass. */
class SmokeBlindTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aCloudRaisesAGlassRingThatMeltsAwayAfterThreeSeconds() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.FIRST, SmokeBlind.class)).isNotNull();

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(glass()).isPositive();
    bench.advance(61);
    assertThat(glass()).isZero();
  }

  @Test
  void withoutGunpowderNoRingRises() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "dirt");

    assertThat(glass()).isZero();
  }

  @Test
  void theRingCannotBeMinedOrBlownUpForItsGlass() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);
    PairTests.throwPellet(bench, "gunpowder");
    BlockRef ring = first();

    BlockBreakEvent mined = bench.breakBlock(ring);
    EntityExplodeEvent boom = bench.adapt.post(new EntityExplodeEvent(PairTests.mob(bench), ring.location(),
        new ArrayList<>(List.of(ring)), 1F));

    assertThat(mined.isCancelled()).isTrue();
    assertThat(boom.blocks()).isEmpty();
  }

  @Test
  void aRingLeftStandingByACrashIsClearedWhenItsChunkLoads() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);
    PairTests.throwPellet(bench, "gunpowder");
    assertThat(glass()).isPositive();

    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(-1, 0), ChunkEvent.Phase.LOAD, false));
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, -1), ChunkEvent.Phase.LOAD, false));
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(-1, -1), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(glass()).isZero();
  }

  private BlockRef first() {
    for (int x = -8; x <= 8; x++) {
      for (int y = -4; y <= 4; y++) {
        for (int z = -6; z <= 10; z++) {
          BlockRef block = bench.world.blockAt(x, SignatureBench.Y + y, z);
          if (Id.minecraft("tinted_glass").equals(block.type())) {
            return block;
          }
        }
      }
    }
    throw new AssertionError("no ring");
  }

  private int glass() {
    int found = 0;
    for (int x = -8; x <= 8; x++) {
      for (int y = -4; y <= 4; y++) {
        for (int z = -6; z <= 10; z++) {
          BlockRef block = bench.world.blockAt(x, SignatureBench.Y + y, z);
          if (Id.minecraft("tinted_glass").equals(block.type())) {
            found++;
          }
        }
      }
    }
    return found;
  }
}
