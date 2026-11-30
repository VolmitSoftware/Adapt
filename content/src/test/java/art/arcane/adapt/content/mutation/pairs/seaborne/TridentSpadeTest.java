package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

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
}
