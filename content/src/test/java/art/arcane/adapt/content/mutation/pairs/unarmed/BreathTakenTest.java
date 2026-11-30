package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillSeaborne;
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

/** Unarmed leading Seaborne, third ability: Breath Taken refills air on a kill in water. */
class BreathTakenTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillSeaborne.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private BreathTaken learn(int level) {
    bench.ability("unarmed", "seaborne", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "seaborne", AbilitySlot.THIRD, BreathTaken.class);
  }

  @Test
  void aKillInWaterRefillsAirAndGivesThreeSecondsOfGraceAtTheFirstLevel() {
    learn(1);
    bench.player.setInWater(true);
    bench.player.setRemainingAir(40);

    moves.kill(zombie);

    assertThat(bench.player.remainingAir()).isEqualTo(bench.player.maximumAir());
    assertThat(bench.player.effect(Id.minecraft("dolphins_grace")).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelGivesEightSeconds() {
    learn(3);
    bench.player.setInWater(true);

    moves.kill(zombie);

    assertThat(bench.player.effect(Id.minecraft("dolphins_grace")).durationTicks()).isEqualTo(160);
  }

  @Test
  void aKillOnLandGivesNothing() {
    learn(3);
    bench.player.setRemainingAir(40);

    moves.kill(zombie);

    assertThat(bench.player.remainingAir()).isEqualTo(40);
  }
}
