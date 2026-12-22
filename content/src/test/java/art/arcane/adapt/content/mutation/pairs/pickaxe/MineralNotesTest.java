package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Discovery, second ability: Mineral Notes studies mined ore and stretches Quarry Sense for it. */
class MineralNotesTest {
  private static final Id DIAMOND = Id.minecraft("diamond_ore");

  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryDisplays displays;
  private PickaxeQuarrySense sense;
  private MineralNotes notes;
  private String channel;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillDiscovery.class));
    bench.kit.mutate("pickaxe", "discovery");
    sense = PickaxeKit.learn(bench, "pickaxe", PickaxeQuarrySense.class, 1);
    bench.player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    bench.player.setSneaking(true);
    displays = DiscoveryDisplays.install();
    bench.world.set(3, 60, 0, "coal_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.SECOND, level);
    notes = bench.handler("pickaxe", "discovery", AbilitySlot.SECOND, MineralNotes.class);
    channel = notes.getId().toString();
  }

  private void study(String type, int count) {
    for (int index = 0; index < count; index++) {
      PickaxeKit.mine(bench, bench.world.set(index % 20, 40, 30 + index / 20, type).blockAt(index % 20, 40, 30 + index / 20));
    }
  }

  /** The scan runs on worker time, so let real time pass while the ticks advance. */
  private void scanAndWait(boolean expectMarks) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
    for (int round = 0; round < 1200; round++) {
      bench.advance(2);
      if (expectMarks && !displays.on(channel).isEmpty() && round > 10) {
        break;
      }
      if (!expectMarks && round > 80) {
        break;
      }
      try {
        Thread.sleep(25L);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
  }

  /** A slab of ore between x from and to, 13 by 13 across. */
  private void slab(String type, int from, int to) {
    for (int x = from; x <= to; x++) {
      for (int y = 54; y <= 66; y++) {
        for (int z = -6; z <= 6; z++) {
          bench.world.set(x, y, z, type);
        }
      }
    }
  }

  private long farMarks(int minX) {
    return displays.keys(channel).stream().filter((String key) -> {
      String[] at = key.substring("ore-".length()).split(":");
      return Integer.parseInt(at[0]) >= minX;
    }).count();
  }

  @Test
  void aKindBecomesStudiedAtItsThreshold() {
    learn(1);

    study("diamond_ore", 15);
    assertThat(notes.studied(bench.player, DIAMOND)).isFalse();
    study("diamond_ore", 1);

    assertThat(notes.studied(bench.player, DIAMOND)).isTrue();
    assertThat(notes.studied(bench.player, Id.minecraft("iron_ore"))).isFalse();
    assertThat(bench.player.actionBars()).anyMatch((String line) -> line.contains("Diamond studied"));
  }

  @Test
  void aStepShowsTheNotesOnTheActionBar() {
    learn(1);

    study("diamond_ore", 4);

    assertThat(bench.player.actionBars()).anyMatch((String line) -> line.contains("Diamond notes 25%"));
  }

  @Test
  void aScanFindsAStudiedOreBeyondTheNormalRadius() {
    learn(1);
    study("diamond_ore", 16);
    int radius = sense.getScanRadius(1);
    slab("diamond_ore", radius + 2, radius + 3);

    scanAndWait(true);

    assertThat(farMarks(radius + 2)).isPositive();
  }

  @Test
  void unstudiedKindsKeepTheNormalRadius() {
    learn(1);
    study("diamond_ore", 16);
    int radius = sense.getScanRadius(1);
    slab("iron_ore", radius + 2, radius + 3);

    scanAndWait(false);

    assertThat(farMarks(radius + 2)).isZero();
  }

  @Test
  void levelOneStopsAtItsOwnReach() {
    learn(1);
    study("diamond_ore", 16);
    int radius = sense.getScanRadius(1);
    int beyondLevelOne = (int) Math.round(radius * 1.5D) + 2;
    slab("diamond_ore", beyondLevelOne, beyondLevelOne + 2);

    scanAndWait(false);

    assertThat(farMarks(beyondLevelOne)).isZero();
  }

  @Test
  void aHigherLevelReachesFarther() {
    learn(3);
    study("diamond_ore", 16);
    int radius = sense.getScanRadius(1);
    int beyondLevelOne = (int) Math.round(radius * 1.5D) + 2;
    slab("diamond_ore", beyondLevelOne, beyondLevelOne + 2);

    scanAndWait(true);

    assertThat(farMarks(beyondLevelOne)).isPositive();
  }

  @Test
  void aStudiedKindOutlinesItsWholeVein() {
    learn(1);
    study("diamond_ore", 16);
    bench.world.set(3, 60, 0, "diamond_ore").set(4, 60, 0, "diamond_ore").set(5, 60, 0, "diamond_ore")
        .set(3, 61, 0, "diamond_ore");

    scanAndWait(true);

    assertThat(displays.keys(channel)).contains("ore-3:60:0", "ore-4:60:0", "ore-5:60:0", "ore-3:61:0");
  }

  @Test
  void placedOresDoNotCount() {
    learn(1);
    PlacedBlocks marks = PlacedBlocks.install();
    try {
      for (int index = 0; index < 16; index++) {
        BlockRef placed = bench.world.set(index, 40, 30, "diamond_ore").blockAt(index, 40, 30);
        XpProvenance.recordPlacement(placed, bench.player);
        PickaxeKit.mine(bench, placed);
      }
    } finally {
      marks.uninstall();
    }

    assertThat(notes.progress(bench.player, DIAMOND)).isZero();
    assertThat(notes.studied(bench.player, DIAMOND)).isFalse();
  }

  @Test
  void aTinyBudgetStaysWithinItsChecks() {
    learn(1);
    study("diamond_ore", 16);
    notes.getConfig().shellChecks = 1;
    int radius = sense.getScanRadius(1);
    bench.world.set(radius + 3, 61, 0, "diamond_ore");

    scanAndWait(false);

    assertThat(farMarks(radius + 3)).isZero();
  }

  @Test
  void progressSurvivesARelog() {
    learn(1);
    study("diamond_ore", 16);

    bench.restart();

    MineralNotes again = bench.handler("pickaxe", "discovery", AbilitySlot.SECOND, MineralNotes.class);
    assertThat(again.studied(bench.player, DIAMOND)).isTrue();
  }

  @Test
  void withoutTheAbilityNothingIsStudied() {
    notes = bench.handler("pickaxe", "discovery", AbilitySlot.SECOND, MineralNotes.class);

    study("diamond_ore", 16);

    assertThat(notes.progress(bench.player, DIAMOND)).isZero();
  }
}
