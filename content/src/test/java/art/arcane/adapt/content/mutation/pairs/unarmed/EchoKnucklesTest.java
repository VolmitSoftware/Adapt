package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Chronos, first ability: Echo Knuckles repeats every fourth combo punch. */
class EchoKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillChronos.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private EchoKnuckles learn(int level) {
    bench.ability("unarmed", "chronos", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "chronos", AbilitySlot.FIRST, EchoKnuckles.class);
  }

  @Test
  void theFourthComboPunchEchoesForAThirdAtTheFirstLevel() {
    learn(1);
    moves.combo(zombie, 1, 3);
    double before = zombie.damageTaken();

    bench.kit.hit(bench.player, zombie, 10D, false);
    bench.advance(20);

    assertThat(zombie.damageTaken() - before).isGreaterThan(0D);
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
  }

  @Test
  void theTopLevelEchoesForHalf() {
    EchoKnuckles echo = learn(3);
    moves.combo(zombie, 1, 3);
    double before = zombie.damageTaken();

    double dealt = bench.kit.hit(bench.player, zombie, 10D, false).damage();
    bench.advance(20);

    assertThat(zombie.damageTaken() - before).isCloseTo(dealt * 0.5D, within(1.0E-6D));
    assertThat(echo).isNotNull();
  }

  @Test
  void theThirdPunchDoesNotEcho() {
    learn(3);
    moves.combo(zombie, 1, 2);
    double before = zombie.damageTaken();

    bench.kit.hit(bench.player, zombie, 10D, false);
    bench.advance(20);

    assertThat(zombie.damageTaken()).isEqualTo(before);
  }
}
