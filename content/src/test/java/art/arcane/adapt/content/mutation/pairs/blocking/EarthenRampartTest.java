package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Excavation, first ability: Earthen Rampart heaps a short wall of the ground you stand on. */
class EarthenRampartTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "excavation", SkillExcavation.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id DIRT = Id.minecraft("dirt");

  @Test
  void raisingTheShieldOnDirtHeapsAWallThatCrumbles() {
    shield.ability(AbilitySlot.FIRST, 1, EarthenRampart.class);
    ground("dirt");
    shield.shield();

    shield.raise();
    assertThat(wallBlocks()).isEqualTo(2);

    shield.bench.advance(61);
    assertThat(wallBlocks()).isZero();
  }

  @Test
  void theTopLevelHeapsThreeWideAndTwoHigh() {
    shield.ability(AbilitySlot.FIRST, 3, EarthenRampart.class);
    ground("dirt");
    shield.shield();

    shield.raise();

    assertThat(wallBlocks()).isEqualTo(6);
  }

  @Test
  void stoneUnderfootHeapsNothing() {
    shield.ability(AbilitySlot.FIRST, 3, EarthenRampart.class);
    ground("stone");
    shield.shield();

    shield.raise();

    assertThat(wallBlocks()).isZero();
  }

  @Test
  void gravelHeapsAWallThatCannotFall() {
    shield.ability(AbilitySlot.FIRST, 3, EarthenRampart.class);
    ground("gravel");
    shield.shield();

    shield.raise();

    int gravel = 0;
    int standing = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 1; y++) {
        Id type = shield.bench.world.blockAt(x, SignatureBench.Y + y, 2).type();
        gravel += type.equals(Id.minecraft("gravel")) ? 1 : 0;
        standing += type.equals(Id.minecraft("coarse_dirt")) ? 1 : 0;
      }
    }
    assertThat(gravel).isZero();
    assertThat(standing).isEqualTo(6);

    shield.bench.advance(101);
    assertThat(shield.bench.world.blockAt(0, SignatureBench.Y, 2).isAir()).isTrue();
  }

  @Test
  void snowLayersUnderfootHeapAWallOfSnowBlocks() {
    shield.ability(AbilitySlot.FIRST, 1, EarthenRampart.class);
    ground("snow");
    shield.shield();

    shield.raise();

    int snowBlocks = 0;
    for (int x = -1; x <= 1; x++) {
      Id type = shield.bench.world.blockAt(x, SignatureBench.Y, 2).type();
      assertThat(type).isNotEqualTo(Id.minecraft("snow"));
      snowBlocks += type.equals(Id.minecraft("snow_block")) ? 1 : 0;
    }
    assertThat(snowBlocks).isEqualTo(2);
  }

  private void ground(String block) {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 0), FakeBlockState.of(block));
  }

  private int wallBlocks() {
    int count = 0;
    for (int x = -1; x <= 1; x++) {
      for (int y = 0; y <= 2; y++) {
        BlockRef block = shield.bench.world.blockAt(x, SignatureBench.Y + y, 2);
        count += block.type().equals(DIRT) ? 1 : 0;
      }
    }
    return count;
  }
}
