package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeProjectile;

import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class CraterSalvageTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillExcavation.class, "excavation");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void blocksNearAGhastBlastComeToYou() {
    nether.learn(AbilitySlot.THIRD, 1, CraterSalvage.class);

    EntityExplodeEvent e = blast();

    assertThat(e.blocks()).hasSize(1);
    assertThat(nether.bench.count(Id.minecraft("netherrack"))).isEqualTo(1);
  }

  @Test
  void theTopLevelSalvagesWider() {
    nether.learn(AbilitySlot.THIRD, 3, CraterSalvage.class);

    assertThat(blast().blocks()).isEmpty();
  }

  @Test
  void otherBlastsAreLeftAlone() {
    nether.learn(AbilitySlot.THIRD, 3, CraterSalvage.class);
    List<BlockRef> blocks = rack();

    EntityExplodeEvent e = nether.bench.adapt.post(new EntityExplodeEvent(nether.mob("creeper", 3D, 0.5D),
        new Loc(nether.bench.world, 3.5D, 61.5D, 0.5D), blocks, 1F));

    assertThat(e.blocks()).hasSize(2);
  }

  private EntityExplodeEvent blast() {
    Loc at = new Loc(nether.bench.world, 3.5D, 61.5D, 0.5D);
    FakeProjectile fireball = nether.fireball(at);
    return nether.bench.adapt.post(new EntityExplodeEvent(fireball, at, rack(), 1F));
  }

  private List<BlockRef> rack() {
    List<BlockRef> blocks = new ArrayList<>();
    for (BlockPos pos : List.of(new BlockPos(3, 61, 0), new BlockPos(5, 61, 0))) {
      nether.bench.world.set(pos, FakeBlockState.of("netherrack"));
      blocks.add(nether.bench.world.blockAt(pos));
    }
    return blocks;
  }
}
