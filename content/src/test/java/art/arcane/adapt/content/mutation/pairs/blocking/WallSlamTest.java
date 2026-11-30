package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Architect, second ability: Wall Slam stuns what you bash into a placed wall. */
class WallSlamTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id SLOWNESS = Id.minecraft("slowness");

  @Test
  void aBashIntoAPlacedWallStunsAndHitsHarder() {
    shield.ability(AbilitySlot.SECOND, 1, WallSlam.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    try (MockedStatic<XpProvenance> provenance = placedWall()) {
      double damage = shield.bash(target, 4D).damage();
      shield.bench.advance(2);

      assertThat(target.effect(SLOWNESS).amplifier()).isEqualTo(10);
      assertThat(target.effect(SLOWNESS).durationTicks()).isEqualTo(20);
      assertThat(damage).isCloseTo(4D + 3.5D + 2D, within(0.001D));
    }
  }

  @Test
  void theTopLevelStunsLonger() {
    shield.ability(AbilitySlot.SECOND, 3, WallSlam.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    try (MockedStatic<XpProvenance> provenance = placedWall()) {
      shield.bash(target, 4D);
      shield.bench.advance(2);

      assertThat(target.effect(SLOWNESS).durationTicks()).isEqualTo(40);
    }
  }

  @Test
  void aNaturalWallDoesNothing() {
    shield.ability(AbilitySlot.SECOND, 3, WallSlam.class);
    FakeLiving target = shield.zombie(0.5D, 2.5D);
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("stone"));

    shield.bash(target, 4D);
    shield.bench.advance(2);

    assertThat(target.effect(SLOWNESS) == null || target.effect(SLOWNESS).amplifier() < 10).isTrue();
  }

  private MockedStatic<XpProvenance> placedWall() {
    shield.bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("cobblestone"));
    MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS);
    provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
        .thenAnswer((InvocationOnMock call) -> Id.minecraft("cobblestone").equals(call.<BlockRef>getArgument(0).type()));
    return provenance;
  }
}
