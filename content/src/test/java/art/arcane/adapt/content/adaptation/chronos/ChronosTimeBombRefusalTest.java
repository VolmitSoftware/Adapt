package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.content.item.ChronoTimeBombItem;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A Time Bomb thrown without the adaptation that carries it is refused with its name. */
class ChronosTimeBombRefusalTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMutatedLineWithoutFrozenMomentIsToldToLearnIt() {
    bench.kit.mutate("chronos", "axes");
    bench.player.holding(ChronoTimeBombItem.withData());

    PlayerInteractEvent e = bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(e.useItem()).isEqualTo(UseResult.DENY);
    assertThat(bench.player.actionBars()).last().asString().contains("Frozen Moment");
  }

  @Test
  void anUnmutatedLineIsToldToLearnTimeBomb() {
    bench.player.holding(ChronoTimeBombItem.withData());

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(bench.player.actionBars()).last().asString().contains("Time Bomb");
  }
}
