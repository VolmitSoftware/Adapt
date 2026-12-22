package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class RiverbedBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillSeaborne.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private RiverbedBurrow learn(int level) {
    Ground.setUp(bench, "seaborne", AbilitySlot.THIRD, level, Map.of());
    return bench.handler("excavation", "seaborne", AbilitySlot.THIRD, RiverbedBurrow.class);
  }

  /** Digs the sand at (0, 60, z) with water above it, without sneaking. */
  private void wetDig(int z) {
    bench.player.setSneaking(false);
    bench.world.set(0, 61, z, "water");
    Ground.dig(bench, 0, 60, z, "sand");
  }

  private boolean marked() {
    return marks() > 0;
  }

  private long marks() {
    return bench.player.heardSounds().stream().filter(Sounds.BLOCK_BARREL_CLOSE::equals).count();
  }

  @Test
  void aPlainShovelDigUnderWaterMarksTheChestNearby() {
    bench.world.set(4, 56, 0, "chest");
    learn(1);

    wetDig(0);

    assertThat(marked()).isTrue();
  }

  @Test
  void theFallbackChestMarkIsShownOnlyToTheDigger() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    try {
      bench.world.set(4, 56, 0, "chest");
      learn(1);

      wetDig(0);

      verify(displays).showBlock(anyString(), eq("chest-4:56:0"), same(bench.player), any(), any(), any(), anyInt());
      assertThat(bench.world.blockDisplays()).noneMatch((FakeWorld.DisplayRequest shown) -> shown.location().blockX() == 4);
    } finally {
      AdaptPorts.uninstall(ViewerDisplayPort.class);
    }
  }

  @Test
  void aDryDigOnLandMarksNothing() {
    bench.world.set(4, 56, 0, "chest");
    learn(3);

    Ground.dig(bench, 0, 60, 0, "sand");

    assertThat(marked()).isFalse();
  }

  @Test
  void standingInWaterCountsAsAWetDig() {
    bench.world.set(4, 56, 0, "chest");
    learn(1);
    bench.player.setInWater(true);

    Ground.dig(bench, 0, 60, 0, "sand");

    assertThat(marked()).isTrue();
  }

  @Test
  void aPlacedChestUnderWaterIsNotMarked() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.set(4, 56, 0, "chest").blockAt(4, 56, 0), null);
      learn(3);

      wetDig(0);

      verify(displays, never()).showBlock(anyString(), anyString(), any(), any(), any(), any(), anyInt());
    } finally {
      store.uninstall();
      AdaptPorts.uninstall(ViewerDisplayPort.class);
    }
  }

  @Test
  void suspiciousSandIsMarkedWhenNoChestIsInRange() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    try {
      bench.world.set(3, 58, 2, "suspicious_sand").blockEntity(new BlockPos(3, 58, 2));
      learn(1);

      wetDig(0);

      verify(displays).showBlock(anyString(), eq("chest-3:58:2"), same(bench.player), any(), any(), any(), anyInt());
    } finally {
      AdaptPorts.uninstall(ViewerDisplayPort.class);
    }
  }

  @Test
  void chestsAreMarkedBeforeSuspiciousSand() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    try {
      RiverbedBurrow burrow = learn(1);
      burrow.getConfig().maxMarks = 1;
      bench.world.set(1, 58, 1, "suspicious_sand").blockEntity(new BlockPos(1, 58, 1));
      bench.world.set(6, 56, 0, "barrel");

      wetDig(0);

      verify(displays).showBlock(anyString(), eq("chest-6:56:0"), same(bench.player), any(), any(), any(), anyInt());
      verify(displays, never()).showBlock(anyString(), eq("chest-1:58:1"), any(), any(), any(), any(), anyInt());
    } finally {
      AdaptPorts.uninstall(ViewerDisplayPort.class);
    }
  }

  @Test
  void aSecondWetDigInsideTheScanGapDoesNotScanAgain() {
    learn(1);
    wetDig(0);
    bench.world.set(4, 56, 0, "chest");

    wetDig(2);

    assertThat(marked()).isFalse();
  }

  @Test
  void aMissStartsNoCooldown() {
    RiverbedBurrow burrow = learn(1);
    burrow.getConfig().scanGapMillis = 0L;
    wetDig(0);
    bench.world.set(4, 56, 0, "chest");

    wetDig(2);

    assertThat(marked()).isTrue();
  }

  @Test
  void aMarkStartsTheCooldown() {
    RiverbedBurrow burrow = learn(1);
    burrow.getConfig().scanGapMillis = 0L;
    bench.world.set(4, 56, 0, "chest");
    wetDig(0);

    wetDig(2);

    assertThat(marks()).isEqualTo(1L);
  }
}
