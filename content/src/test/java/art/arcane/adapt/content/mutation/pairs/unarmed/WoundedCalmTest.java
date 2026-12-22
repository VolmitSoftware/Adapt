package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Hunter, second ability: Wounded Calm speeds Meditation up while you are hurt. */
class WoundedCalmTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private WoundedCalm calm;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHunter.class));
    moves = new UnarmedMoves(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aVisibleThreatLetsAHealthyHunterPrepare() {
    learn(3);
    MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 3.5D).trait(EntityTrait.MONSTER);
    moves.meditate();
    double before = bench.player.absorption();
    calm.onTick();
    assertThat(bench.player.absorption() - before).isCloseTo(0.75D, within(1.0E-9D));
  }

  @Test
  void aHurtMeditatorGainsHalfAgainAsMuchAtTheFirstLevel() {
    learn(1);
    bench.player.setHealth(6D);
    moves.meditate();
    double before = bench.player.absorption();

    calm.onTick();

    assertThat(bench.player.absorption() - before).isCloseTo(0.25D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelGainsTwoAndAHalfTimesAsMuch() {
    learn(3);
    bench.player.setHealth(6D);
    moves.meditate();
    double before = bench.player.absorption();

    calm.onTick();

    assertThat(bench.player.absorption() - before).isCloseTo(0.75D, within(1.0E-9D));
  }

  @Test
  void aHealthyMeditatorGainsNothingExtra() {
    learn(3);
    moves.meditate();
    double before = bench.player.absorption();

    calm.onTick();

    assertThat(bench.player.absorption()).isEqualTo(before);
  }

  private void learn(int level) {
    bench.ability("unarmed", "hunter", AbilitySlot.SECOND, level);
    calm = bench.handler("unarmed", "hunter", AbilitySlot.SECOND, WoundedCalm.class);
  }
}
