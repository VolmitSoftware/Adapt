package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class StriderPaverTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void ridingAStriderPavesTheLavaUnderIt() {
    StriderPaver ability = nether.learn(AbilitySlot.THIRD, 1, StriderPaver.class);
    FakeLiving strider = overLava();

    ability.ride(nether.riding(strider));

    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 0)).type()).isEqualTo(Id.minecraft("basalt"));
  }

  @Test
  void aStriderFloatingInTheSurfaceLavaPavesTheSurfaceAheadAndNotBelow() {
    StriderPaver ability = nether.learn(AbilitySlot.THIRD, 1, StriderPaver.class);
    FakeLiving strider = overLava();
    strider.moveTo(new Loc(nether.bench.world, 0.5D, SignatureBench.Y - 0.5D, 0.5D));

    ability.ride(nether.riding(strider));

    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 1)).type()).isEqualTo(Id.minecraft("basalt"));
    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 0)).type()).isEqualTo(Id.minecraft("lava"));
    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 2, 1)).type()).isNotEqualTo(Id.minecraft("basalt"));
  }

  @Test
  void thePathMeltsBack() {
    StriderPaver ability = nether.learn(AbilitySlot.THIRD, 1, StriderPaver.class);
    ability.getConfig().pathTicks = 5;
    FakeLiving strider = overLava();
    ability.ride(nether.riding(strider));

    nether.bench.advance(6);

    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 0)).type()).isEqualTo(Id.minecraft("lava"));
  }

  @Test
  void onFootNothingIsPaved() {
    StriderPaver ability = nether.learn(AbilitySlot.THIRD, 3, StriderPaver.class);
    overLava();

    ability.ride(nether.bench.player);

    assertThat(nether.bench.world.blockAt(new BlockPos(0, SignatureBench.Y - 1, 0)).type()).isEqualTo(Id.minecraft("lava"));
  }

  private FakeLiving overLava() {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 4; z++) {
        nether.bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("lava"));
      }
    }
    return nether.mob("strider", 0.5D, 0.5D);
  }
}
