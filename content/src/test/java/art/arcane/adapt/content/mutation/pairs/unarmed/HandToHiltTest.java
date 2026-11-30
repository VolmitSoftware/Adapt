package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Swords, second ability: Hand to Hilt turns combo stacks into Blade Flow. */
class HandToHiltTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillSwords.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private HandToHilt learn(int level) {
    bench.ability("unarmed", "swords", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "swords", AbilitySlot.SECOND, HandToHilt.class);
  }

  private TempestFlow flow() {
    return bench.upgrade("swords", TempestFlow.class, 1);
  }

  private void drawSword() {
    bench.player.inventory().setItem(1, FakeItem.of("iron_sword"));
    bench.adapt.post(new PlayerItemHeldEvent(bench.player, 0, 1));
  }

  @Test
  void fourComboStacksBecomeTwoBladeFlowStacksAtTheFirstLevel() {
    learn(1);
    TempestFlow flow = flow();
    moves.combo(zombie, 1, 4);

    drawSword();

    assertThat(flow.flow.stacks(bench.player.uuid(), System.currentTimeMillis())).isEqualTo(2);
    assertThat(UnarmedKit.stacks(bench.player)).isZero();
  }

  @Test
  void theTopLevelKeepsEveryStack() {
    learn(3);
    TempestFlow flow = flow();
    moves.combo(zombie, 1, 4);

    drawSword();

    assertThat(flow.flow.stacks(bench.player.uuid(), System.currentTimeMillis())).isEqualTo(Math.min(4,
        flow.getStackCap(1)));
  }

  @Test
  void drawingASwordWithNoComboChangesNothing() {
    learn(3);
    TempestFlow flow = flow();

    drawSword();

    assertThat(flow.flow.stacks(bench.player.uuid(), System.currentTimeMillis())).isZero();
  }
}
