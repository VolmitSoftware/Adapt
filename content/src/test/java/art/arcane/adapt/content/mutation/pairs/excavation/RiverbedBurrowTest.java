package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class RiverbedBurrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillSeaborne.class));
    bench.player.holding(Ground.shovel());
    bench.player.setFoodLevel(20);
    Ground.column(bench, 0, 0, 60, 55, "dirt");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    Ground.setUp(bench, "seaborne", AbilitySlot.THIRD, level, Map.of());
    Ground.landshaper(bench);
    if (level > 0) {
      assertThat(bench.handler("excavation", "seaborne", AbilitySlot.THIRD, RiverbedBurrow.class)).isNotNull();
    }
  }

  private void toBottom() {
    bench.player.teleport(new Loc(bench.world, 0.5D, 55D, 0.5D), TeleportCause.PLUGIN);
  }

  @Test
  void aShaftUnderWaterMarksTheChestNearby() {
    bench.world.set(0, 61, 0, "water");
    bench.world.set(4, 56, 0, "chest");
    learn(1);

    bench.player.setSneaking(true);
    bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, 60, 0));
    bench.advance(2);
    for (int y = 50; y <= 60; y++) {
      if (bench.world.blockAt(0, y, 0).isAir()) {
        bench.world.set(0, y, 0, "water");
      }
    }
    bench.advance(Burrows.SETTLE_TICKS + 20);

    assertThat(bench.player.heardSounds()).as("the shaft floods before it settles").contains(art.arcane.adapt.api.fx.Sounds.BLOCK_BARREL_CLOSE);
  }

  @Test
  void theFallbackChestMarkIsShownOnlyToTheDigger() {
    ViewerDisplayPort displays = mock(ViewerDisplayPort.class);
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    try {
      bench.world.set(0, 61, 0, "water");
      bench.world.set(4, 56, 0, "chest");
      learn(1);

      bench.player.setSneaking(true);
      bench.platform.protection().attemptBreak(bench.player, bench.world.blockAt(0, 60, 0));
      bench.advance(2);
      for (int y = 50; y <= 60; y++) {
        if (bench.world.blockAt(0, y, 0).isAir()) {
          bench.world.set(0, y, 0, "water");
        }
      }
      bench.advance(Burrows.SETTLE_TICKS + 20);

      verify(displays).showBlock(anyString(), eq("chest-4:56:0"), same(bench.player), any(), any(), any(), anyInt());
      assertThat(bench.world.blockDisplays()).noneMatch((FakeWorld.DisplayRequest shown) -> shown.location().blockX() == 4);
    } finally {
      AdaptPorts.uninstall(ViewerDisplayPort.class);
    }
  }

  @Test
  void aDryShaftMarksNothing() {
    bench.world.set(4, 56, 0, "chest");
    learn(3);

    Ground.sink(bench);

    assertThat(bench.player.heardSounds()).doesNotContain(art.arcane.adapt.api.fx.Sounds.BLOCK_BARREL_CLOSE);
  }
}
