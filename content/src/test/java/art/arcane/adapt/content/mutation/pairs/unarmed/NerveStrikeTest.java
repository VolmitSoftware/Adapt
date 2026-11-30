package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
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

/** Unarmed leading Stealth, second ability: Nerve Strike presses harder from an unseen hit. */
class NerveStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillStealth.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private NerveStrike learn(int level) {
    bench.ability("unarmed", "stealth", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "stealth", AbilitySlot.SECOND, NerveStrike.class);
  }

  @Test
  void anUnseenComboHitAddsASecondSlownessStepAndSilencesAtTheFirstLevel() {
    learn(1);

    moves.combo(zombie, 1, 1);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(1);
    assertThat(zombie.isSilent()).isTrue();
    bench.advance(60);
    assertThat(zombie.isSilent()).isFalse();
  }

  @Test
  void theTopLevelAddsThreeSteps() {
    learn(3);

    moves.combo(zombie, 1, 1);

    assertThat(zombie.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(2);
  }

  @Test
  void withoutUnbrokenComboNothingHappens() {
    learn(3);

    bench.kit.hit(bench.player, zombie, 1D, false);

    assertThat(zombie.isSilent()).isFalse();
  }
}
