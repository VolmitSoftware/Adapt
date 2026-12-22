package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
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

/** Unarmed leading Rift, third ability: Blink Charge closes the last stretch. */
class BlinkChargeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRift.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private BlinkCharge learn(int level) {
    bench.ability("unarmed", "rift", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "rift", AbilitySlot.THIRD, BlinkCharge.class);
  }

  private FakeLiving farZombie(double z) {
    return MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, z);
  }

  @Test
  void aChargeThatFallsShortBlinksYouToTheTargetAtTheFirstLevel() {
    learn(1);
    FakeLiving far = farZombie(5D);
    zombie.remove();
    bench.player.setSprinting(true);

    moves.swing();

    assertThat(bench.player.location().z()).isGreaterThan(3D);
    assertThat(far.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theFirstLevelCannotReachEightBlocksOut() {
    learn(1);
    FakeLiving far = farZombie(8.6D);
    zombie.remove();
    bench.player.setSprinting(true);

    moves.swing();

    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void theTopLevelReachesSevenBlocksOut() {
    learn(3);
    FakeLiving far = farZombie(6.6D);
    zombie.remove();
    bench.player.setSprinting(true);

    moves.swing();

    assertThat(far.damageTaken()).isPositive();
  }
}
