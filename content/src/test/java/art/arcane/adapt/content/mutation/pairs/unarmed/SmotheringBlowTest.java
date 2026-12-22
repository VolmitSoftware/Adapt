package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillNether;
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

/** Unarmed leading Nether, third ability: Smothering Blow puts you out on a kill. */
class SmotheringBlowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillNether.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SmotheringBlow learn(int level) {
    bench.ability("unarmed", "nether", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "nether", AbilitySlot.THIRD, SmotheringBlow.class);
  }

  @Test
  void aBareHandKillWhileBurningPutsYouOutAtTheFirstLevel() {
    learn(1);
    bench.player.setFireTicks(100);

    moves.kill(zombie);

    assertThat(bench.player.fireTicks()).isZero();
    assertThat(bench.player.effect(Id.minecraft("fire_resistance")).durationTicks()).isEqualTo(60);
  }

  @Test
  void theTopLevelGivesEightSeconds() {
    learn(3);
    bench.player.setFireTicks(100);

    moves.kill(zombie);

    assertThat(bench.player.effect(Id.minecraft("fire_resistance")).durationTicks()).isEqualTo(160);
  }

  @Test
  void aWildKillProtectsYouBeforeYouBurn() {
    learn(3);

    moves.kill(zombie);

    assertThat(bench.player.effect(Id.minecraft("fire_resistance")).durationTicks()).isEqualTo(160);
  }
}
