package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Architect, first ability: Running Bridge lays glass under a top speed run off an edge. */
class RunningBridgeTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void runningOffAnEdgeAtTopSpeedLaysGlassThatCracksAway() {
    learn(1);
    assertThat(bench.handler("agility", "architect", AbilitySlot.FIRST, RunningBridge.class)).isNotNull();
    AgilityParents.topSpeed(bench);

    runOffEdge();

    BlockRef under = bench.world.blockAt(0, SignatureBench.Y - 1, 0);
    assertThat(under.type()).isEqualTo(GLASS);
    bench.advance(61);
    assertThat(under.isAir()).isTrue();
  }

  @Test
  void aPaneMinedBeforeItCracksDropsNothing() {
    learn(1);
    AgilityParents.topSpeed(bench);
    runOffEdge();
    BlockRef pane = bench.world.blockAt(0, SignatureBench.Y - 1, 0);
    assertThat(pane.type()).isEqualTo(GLASS);

    BlockBreakEvent mined = bench.adapt.post(new BlockBreakEvent(bench.player, pane, true, 0));

    assertThat(mined.dropItems()).isFalse();
    assertThat(mined.experience()).isZero();
  }

  @Test
  void aSlowRunOffAnEdgeLaysNothing() {
    learn(3);
    bench.player.setSprinting(true);

    runOffEdge();

    assertThat(bench.world.blockAt(0, SignatureBench.Y - 1, 0).isAir()).isTrue();
  }

  @Test
  void aheadOfTheFirstFallAndAcrossTheGapEvenWithGroundContact() {
    learn(3);
    AgilityParents.topSpeed(bench);
    bench.player.setOnGround(true);
    Loc from = bench.player.location();
    BlockRef bank = bench.world.blockAt(from.add(0, -1, 0));
    bank.setType(Id.minecraft("stone"), false);
    for (int i = 1; i <= 9; i++) {
      Loc to = from.add(0, 0, -1);
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
      assertThat(bench.world.blockAt(to.add(0, -1, 0)).type()).as("step %d", i).isEqualTo(GLASS);
      from = to;
    }
    assertThat(bank.type()).isEqualTo(Id.minecraft("stone"));
  }

  private void runOffEdge() {
    bench.player.setOnGround(true);
    AgilityParents.move(bench);
    bench.player.setOnGround(false);
    AgilityParents.move(bench);
  }

  private void learn(int level) {
    bench.ability("agility", "architect", AbilitySlot.FIRST, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
