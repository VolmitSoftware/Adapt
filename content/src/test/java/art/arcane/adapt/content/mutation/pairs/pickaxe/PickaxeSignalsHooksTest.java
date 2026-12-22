package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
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

/** The break signals the Pickaxes pairs share: a player's own natural break, recent mining and the rock list. */
class PickaxeSignalsHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    adapt.join(player);
    PickaxeSignals.clear();
  }

  @AfterEach
  void stop() {
    PickaxeSignals.clear();
    adapt.close();
  }

  @Test
  void ownNaturalBreakNeedsAnUncancelledPickaxeBreakOfANaturalBlock() {
    BlockRef stone = world.set(0, 60, 0, "stone").blockAt(0, 60, 0);

    assertThat(PickaxeSignals.ownNaturalBreak(new BlockBreakEvent(player, stone, true, 0))).isTrue();

    BlockBreakEvent cancelled = new BlockBreakEvent(player, stone, true, 0);
    cancelled.setCancelled(true);
    assertThat(PickaxeSignals.ownNaturalBreak(cancelled)).isFalse();

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      assertThat(PickaxeSignals.ownNaturalBreak(new BlockBreakEvent(player, stone, true, 0))).isFalse();
    }

    player.holding(FakeItem.of("stick"));
    assertThat(PickaxeSignals.ownNaturalBreak(new BlockBreakEvent(player, stone, true, 0))).isFalse();
  }

  @Test
  void minedWithinRemembersTheLastOwnBreakUntilForgotten() {
    assertThat(PickaxeSignals.minedWithin(player, 10_000L)).isFalse();

    PickaxeSignals.ownNaturalBreak(new BlockBreakEvent(player, world.set(0, 60, 0, "stone").blockAt(0, 60, 0), true, 0));

    assertThat(PickaxeSignals.minedWithin(player, 10_000L)).isTrue();
    PickaxeSignals.forget(player.uuid());
    assertThat(PickaxeSignals.minedWithin(player, 10_000L)).isFalse();
  }

  @Test
  void naturalRockHoldsStoneDeepslateNetherAndEndRockWithTheirOres() {
    assertThat(PickaxeSignals.NATURAL_ROCK).contains(Id.minecraft("stone"), Id.minecraft("deepslate"),
        Id.minecraft("netherrack"), Id.minecraft("blackstone"), Id.minecraft("end_stone"), Id.minecraft("iron_ore"),
        Id.minecraft("deepslate_diamond_ore"), Id.minecraft("nether_quartz_ore"));
    assertThat(PickaxeSignals.NATURAL_ROCK).doesNotContain(Id.minecraft("dirt"), Id.minecraft("obsidian"));
  }
}
