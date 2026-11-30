package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class SoulRoadTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private MockedStatic<XpProvenance> placements;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillArchitect.class, "architect");
    placements = Mockito.mockStatic(XpProvenance.class, Mockito.CALLS_REAL_METHODS);
  }

  @AfterEach
  void stop() {
    placements.close();
    nether.close();
  }

  @Test
  void sprintingOnSoulSoilYouPlacedSpeedsYouUp() {
    nether.learn(AbilitySlot.SECOND, 1, SoulRoad.class);
    road(true);
    double base = nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isGreaterThan(base);
  }

  @Test
  void wildSoulSoilIsNoRoad() {
    nether.learn(AbilitySlot.SECOND, 3, SoulRoad.class);
    road(false);
    double base = nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(base);
  }

  @Test
  void walkingIsNotRunning() {
    nether.learn(AbilitySlot.SECOND, 3, SoulRoad.class);
    road(true);
    nether.bench.player.setSprinting(false);
    double base = nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED);

    nether.step(nether.bench.player);
    nether.bench.advance(1);

    assertThat(nether.bench.player.attributeValue(Attributes.MOVEMENT_SPEED)).isEqualTo(base);
  }

  private void road(boolean placed) {
    BlockPos pos = new BlockPos(0, SignatureBench.Y - 1, 0);
    nether.bench.world.set(pos, FakeBlockState.of("soul_soil"));
    placements.when(() -> XpProvenance.wasPlaced(Mockito.any(BlockRef.class))).thenReturn(placed);
    nether.bench.player.setSprinting(true);
  }
}
