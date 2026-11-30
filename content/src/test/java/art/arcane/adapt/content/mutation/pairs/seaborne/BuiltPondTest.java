package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.xp.PlacementStore;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Architect, third ability: Built Pond boosts bonus catches in ponds you built. */
class BuiltPondTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aPondWalledByPlacedBlocksGivesABonusCatch() {
    BuiltPond ability = sea.ability(AbilitySlot.THIRD, 3, BuiltPond.class);
    ability.getConfig().baseChance = 1D;
    try (PlacementStore placements = new PlacementStore()) {
      pond(true);
      int before = sea.bench.world.items().size();

      sea.catchFish("cod", 11.5D, SignatureBench.Y, 1.5D);

      assertThat(sea.bench.world.items()).hasSize(before + 2);
    }
  }

  @Test
  void aPondInNaturalGroundGivesNothing() {
    BuiltPond ability = sea.ability(AbilitySlot.THIRD, 3, BuiltPond.class);
    ability.getConfig().baseChance = 1D;
    pond(false);
    int before = sea.bench.world.items().size();

    sea.catchFish("cod", 11.5D, SignatureBench.Y, 1.5D);

    assertThat(sea.bench.world.items()).hasSize(before + 1);
  }

  @Test
  void aPondTooSmallForTheLevelGivesNothing() {
    BuiltPond ability = sea.ability(AbilitySlot.THIRD, 1, BuiltPond.class);
    ability.getConfig().baseChance = 1D;
    try (PlacementStore placements = new PlacementStore()) {
      pond(true);
      int before = sea.bench.world.items().size();

      sea.catchFish("cod", 11.5D, SignatureBench.Y, 1.5D);

      assertThat(sea.bench.world.items()).hasSize(before + 1);
    }
  }

  private void pond(boolean placed) {
    for (int x = 9; x <= 13; x++) {
      for (int z = -1; z <= 3; z++) {
        boolean inside = x > 9 && x < 13 && z > -1 && z < 3;
        BlockPos floor = new BlockPos(x, SignatureBench.Y - 1, z);
        BlockPos side = new BlockPos(x, SignatureBench.Y, z);
        sea.bench.world.set(floor, FakeBlockState.of("stone"));
        sea.bench.world.set(side, FakeBlockState.of(inside ? "water" : "stone"));
        if (placed) {
          XpProvenance.recordPlacement(sea.bench.world.blockAt(floor));
          if (!inside) {
            XpProvenance.recordPlacement(sea.bench.world.blockAt(side));
          }
        }
      }
    }
  }
}
