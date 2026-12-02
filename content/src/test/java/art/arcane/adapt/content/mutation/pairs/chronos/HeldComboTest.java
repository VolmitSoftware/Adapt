package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.UseResult;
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

/** Chronos leading Unarmed, first ability: sneak and click a clock to hold the Combo Chain stacks. */
class HeldComboTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private RecallKitBench clicks;
  private UnbrokenCombo chain;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillUnarmed.class));
    clicks = new RecallKitBench(bench);
    zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    bench.player.holding(new FakeItem(RecallKitBench.CLOCK, 1));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theHeldComboOutlastsItsGraceWindow() throws InterruptedException {
    bench.ability("chronos", "unarmed", AbilitySlot.FIRST, 1);
    chain = bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    assertThat(bench.handler("chronos", "unarmed", AbilitySlot.FIRST, HeldCombo.class)).isNotNull();
    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.kit.hit(bench.player, zombie, 2D, false);
    bench.player.setSneaking(true);

    assertThat(clicks.click(InteractAction.RIGHT_CLICK_AIR).useItem()).isEqualTo(UseResult.DENY);

    long window = chain.getComboWindowMillis(1);
    long until = System.currentTimeMillis() + window + 500L;
    while (System.currentTimeMillis() < until) {
      Thread.sleep(50L);
      bench.advance(4);
    }
    assertThat(chain.combo.stacks(bench.player, window, System.currentTimeMillis())).isEqualTo(2);
  }

  @Test
  void withoutAComboTheClickIsLeftAlone() {
    bench.ability("chronos", "unarmed", AbilitySlot.FIRST, 3);
    chain = bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    bench.player.setSneaking(true);

    assertThat(clicks.click(InteractAction.RIGHT_CLICK_AIR).useItem()).isEqualTo(UseResult.DEFAULT);
  }

  @Test
  void aStandingClickIsLeftAlone() {
    bench.ability("chronos", "unarmed", AbilitySlot.FIRST, 3);
    chain = bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    bench.kit.hit(bench.player, zombie, 2D, false);

    assertThat(clicks.click(InteractAction.RIGHT_CLICK_AIR).useItem()).isEqualTo(UseResult.DEFAULT);
  }
}
