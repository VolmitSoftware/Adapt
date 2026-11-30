package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillUnarmed;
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
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Blocking, third ability: Guarded Stillness meditates behind a shield. */
class GuardedStillnessTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillBlocking.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private GuardedStillness learn(int level) {
    bench.ability("unarmed", "blocking", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "blocking", AbilitySlot.THIRD, GuardedStillness.class);
  }

  private void sitWithShield() {
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    bench.player.setSneaking(true);
  }

  @Test
  void aShieldInTheOffHandStillMeditatesAtTheFirstLevel() {
    GuardedStillness still = learn(1);
    sitWithShield();

    still.onTick();
    still.onTick();

    assertThat(bench.player.absorption()).isCloseTo(0.5D, within(1.0E-9D));
  }

  @Test
  void aRaisedShieldBuildsThreeQuartersFasterAtTheTopLevel() {
    GuardedStillness still = learn(3);
    sitWithShield();
    bench.player.setBlocking(true);

    still.onTick();
    still.onTick();

    assertThat(bench.player.absorption()).isCloseTo(0.875D, within(1.0E-9D));
  }

  @Test
  void withoutAShieldNothingBuilds() {
    GuardedStillness still = learn(3);
    bench.player.setSneaking(true);

    still.onTick();
    still.onTick();

    assertThat(bench.player.absorption()).isZero();
  }
}
