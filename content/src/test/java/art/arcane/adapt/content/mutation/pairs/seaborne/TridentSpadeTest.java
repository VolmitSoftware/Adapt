package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.PlacementStore;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Excavation, third ability: Trident Spade digs soft ground a thrown trident hits. */
class TridentSpadeTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aWideThrowLeavesPlacedMaterialAndTheLayerBeneathItAlone() {
    sea.ability(AbilitySlot.THIRD, 3, TridentSpade.class);
    sea.bench.player.setSneaking(true);
    try (PlacementStore store = new PlacementStore()) {
      for (int x = 3; x <= 5; x++) {
        for (int z = -1; z <= 1; z++) {
          for (int y = 0; y < 3; y++) {
            sea.bench.world.set(new BlockPos(x, SignatureBench.Y - y, z), FakeBlockState.of("sand"));
          }
        }
      }
      XpProvenance.recordPlacement(sea.bench.world.blockAt(new BlockPos(5, SignatureBench.Y - 1, 1)), null);
      sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null,
          sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)), null));
      sea.bench.advance(10);
      assertThat(sea.bench.count(Id.minecraft("sand"))).isEqualTo(25);
      assertThat(sea.bench.world.blockAt(new BlockPos(5, SignatureBench.Y - 2, 1)).type()).isEqualTo(Id.minecraft("sand"));
    }
  }

  @Test
  void theTopLevelDigsThreeBlocksAndBringsThemBack() {
    sea.ability(AbilitySlot.THIRD, 3, TridentSpade.class);
    for (int depth = 0; depth < 4; depth++) {
      sea.bench.world.set(new BlockPos(4, SignatureBench.Y - depth, 0), FakeBlockState.of("sand"));
    }

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)), null));
    sea.bench.advance(10);

    assertThat(sea.bench.count(Id.minecraft("sand"))).isEqualTo(3);
    assertThat(sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y - 3, 0)).type()).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void theFirstLevelDigsOneBlock() {
    sea.ability(AbilitySlot.THIRD, 1, TridentSpade.class);
    sea.bench.world.set(new BlockPos(4, SignatureBench.Y, 0), FakeBlockState.of("gravel"));
    sea.bench.world.set(new BlockPos(4, SignatureBench.Y - 1, 0), FakeBlockState.of("gravel"));

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)), null));
    sea.bench.advance(10);

    assertThat(sea.bench.count(Id.minecraft("gravel"))).isEqualTo(1);
  }

  @Test
  void stoneIsLeftAlone() {
    sea.ability(AbilitySlot.THIRD, 3, TridentSpade.class);
    sea.bench.world.set(new BlockPos(4, SignatureBench.Y, 0), FakeBlockState.of("stone"));

    sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)), null));

    assertThat(sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)).type()).isEqualTo(Id.minecraft("stone"));
  }
  @Test
  void everyDugBlockSpraysFromTheHoleMouthWithItsDepth() {
    sea.ability(AbilitySlot.THIRD, 3, TridentSpade.class);
    for (int depth = 0; depth < 4; depth++) {
      sea.bench.world.set(new BlockPos(4, SignatureBench.Y - depth, 0), FakeBlockState.of("sand"));
    }

    try (SeaborneCueSpy spy = new SeaborneCueSpy()) {
      sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(new BlockPos(4, SignatureBench.Y, 0)), null));
      sea.bench.advance(10);

      List<SeaborneCueSpy.Sent> sprays = spy.named("spade_spray");
      assertThat(sprays).extracting((SeaborneCueSpy.Sent spray) -> spray.args().integer("depth", 0)).containsExactly(1, 2, 3);
      assertThat(sprays).allSatisfy((SeaborneCueSpy.Sent spray) -> {
        assertThat(spray.at().position()).isEqualTo(new Vec3(4.5D, SignatureBench.Y + 1D, 0.5D));
        assertThat(spray.args().id("block", null)).isEqualTo(Id.minecraft("sand"));
      });
    }
  }

}
