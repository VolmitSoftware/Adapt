package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Blocking, second ability: Shield Cracker Clap knocks raised shields down. */
class ShieldCrackerClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakePlayer blocker;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBlocking.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    blocker = bench.platform.player("Blocker", 0.5D, SignatureBench.Y, 3.5D);
    blocker.setBlocking(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aClapPutsARaisedShieldDownForTwoSecondsAtTheFirstLevel() {
    bench.ability("unarmed", "blocking", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("unarmed", "blocking", AbilitySlot.SECOND, ShieldCrackerClap.class)).isNotNull();

    moves.clap();

    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(40);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelKeepsTheShieldDownForFourSeconds() {
    bench.ability("unarmed", "blocking", AbilitySlot.SECOND, 3);

    moves.clap();

    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isEqualTo(80);
  }

  @Test
  void aClappedShieldStopsBlockingWhileStillHeldUp() {
    bench.ability("unarmed", "blocking", AbilitySlot.SECOND, 1);

    moves.clap();

    assertThat(blocker.isBlocking()).isFalse();
  }

  @Test
  void noRaisedShieldInFrontMeansNoClap() {
    bench.ability("unarmed", "blocking", AbilitySlot.SECOND, 3);
    blocker.setBlocking(false);

    moves.clap();

    assertThat(blocker.cooldownTicks(BlockingShields.SHIELD)).isZero();
    assertThat(bench.player.heardSounds()).isEmpty();
  }
}
