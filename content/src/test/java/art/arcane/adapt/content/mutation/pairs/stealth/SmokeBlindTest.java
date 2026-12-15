package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockFadeEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Architect, first ability. Smoke Blind raises short-lived cover around the pellet. */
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
  void aCloudRaisesCoverThatMeltsAwayAfterThreeSeconds() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "architect", AbilitySlot.FIRST, SmokeBlind.class)).isNotNull();

    PairTests.throwPellet(bench, "gunpowder");

    assertThat(glass()).isPositive();
    bench.advance(61);
    assertThat(glass()).isZero();
  }

  @Test
  void aBrokenCrestRecedesBeforeTheContinuousLowerScreen() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);
    PairTests.throwPellet(bench, "gunpowder");

    int base = first().y();
    int width = glassAt(base);
    assertThat(width).isPositive();
    assertThat(glassAt(base + 1)).isEqualTo(width);
    int crest = glassAt(base + 2);
    assertThat(crest).isBetween(1, width - 1);
    assertThat(glass()).isEqualTo(width * 2 + crest);
    bench.advance(156);
    assertThat(glassAt(base + 2)).isBetween(1, crest - 1);
    assertThat(glassAt(base)).isEqualTo(width);
    assertThat(glassAt(base + 1)).isEqualTo(width);
    bench.advance(5);
    assertThat(glass()).isZero();
  }

  @Test
  void aSmallBudgetIsNeverExceededByTheLastColumn() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);
    bench.handler("stealth", "architect", AbilitySlot.FIRST, SmokeBlind.class).getConfig().maxBlocks = 5;
    PairTests.throwPellet(bench, "gunpowder");

    assertThat(glass()).isEqualTo(5);
    assertThat(glassAt(first().y())).isEqualTo(5);
  }

  @Test
  void grassOnlyKeepsItsCoverWhileTheScreenStandsAboveIt() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 1);
    PairTests.throwPellet(bench, "gunpowder");
    BlockRef base = first();
    BlockRef grass = base.relative(0, -1, 0);
    grass.setType(Id.minecraft("grass_block"), false);
    BlockStateRef dirt = bench.platform.items().blockState(Id.minecraft("dirt"));

    assertThat(bench.adapt.post(new BlockFadeEvent(grass, dirt)).isCancelled()).isTrue();
    assertThat(bench.adapt.post(new BlockFadeEvent(grass.relative(12, 0, 0), dirt)).isCancelled()).isFalse();
    assertThat(bench.adapt.post(new BlockFadeEvent(grass, bench.platform.items().blockState(Id.minecraft("air"))))
        .isCancelled()).isFalse();

    bench.advance(61);
    base.setType(Id.minecraft("tinted_glass"), false);
    assertThat(bench.adapt.post(new BlockFadeEvent(grass, dirt)).isCancelled()).isFalse();
  }

  @Test
  void withoutGunpowderNoScreenRises() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);

    PairTests.throwPellet(bench, "dirt");

    assertThat(glass()).isZero();
  }

  @Test
  void theScreenCannotBeMinedOrBlownUpForItsGlass() {
    bench.ability("stealth", "architect", AbilitySlot.FIRST, 3);
    PairTests.throwPellet(bench, "gunpowder");
    BlockRef panel = first();

    BlockBreakEvent mined = bench.breakBlock(panel);
    EntityExplodeEvent boom = bench.adapt.post(new EntityExplodeEvent(PairTests.mob(bench), panel.location(),
        new ArrayList<>(List.of(panel)), 1F));

    assertThat(mined.isCancelled()).isTrue();
    assertThat(boom.blocks()).isEmpty();
  }

  @Test
  void aScreenLeftStandingByACrashIsClearedWhenItsChunkLoads() {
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
    throw new AssertionError("no screen");
  }

  private int glass() {
    int found = 0;
    for (int y = -4; y <= 4; y++) {
      found += glassAt(SignatureBench.Y + y);
    }
    return found;
  }

  private int glassAt(int y) {
    int found = 0;
    for (int x = -8; x <= 8; x++) {
      for (int z = -6; z <= 10; z++) {
        BlockRef block = bench.world.blockAt(x, y, z);
        if (Id.minecraft("tinted_glass").equals(block.type())) {
          found++;
        }
      }
    }
    return found;
  }
}
