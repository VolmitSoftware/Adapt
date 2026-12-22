package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** A natural swing is the player's own shovel dig of soft ground nobody placed. */
class DiggingTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class));
    adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aShovelDigOfNaturalSoilIsANaturalSwing() {
    BlockRef dirt = world.set(0, 60, 2, "dirt").blockAt(0, 60, 2);
    BlockRef stone = world.set(1, 60, 2, "stone").blockAt(1, 60, 2);

    assertThat(Digging.naturalSwing(new BlockBreakEvent(player, dirt, true, 0))).isTrue();
    assertThat(Digging.naturalSwing(new BlockBreakEvent(player, stone, true, 0))).isFalse();
    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      assertThat(Digging.naturalSwing(new BlockBreakEvent(player, dirt, true, 0))).isFalse();
    }
    player.holding(FakeItem.of("stick"));
    assertThat(Digging.naturalSwing(new BlockBreakEvent(player, dirt, true, 0))).isFalse();
  }
}
