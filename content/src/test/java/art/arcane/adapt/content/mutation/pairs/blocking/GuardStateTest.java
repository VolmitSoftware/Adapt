package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.SkillPair;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Counter stacks a player built belong to the abilities that build them, and go when the player or they do. */
class GuardStateTest {
  private static final SkillPair BLOCKING_GOLEMANCY = new SkillPair(Id.adapt("blocking"), Id.adapt("golemancy"));

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "golemancy", SkillGolemancy.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void unmutatingDropsTheStacksSoTheNextMutationStartsFresh() {
    capStacks();

    assertThat(SkillMutations.unmutate(shield.bench.profile.getData(), BLOCKING_GOLEMANCY, "Builder"))
        .isEqualTo(SkillMutations.Unmutation.UNMUTATED);
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
  }

  @Test
  void unlearningTheLastStackingAbilityDropsTheStacks() {
    capStacks();

    shield.bench.kit.learn("blocking", "golemancy", AbilitySlot.FIRST, 0);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  @Test
  void unlearningOneOfTwoBlockingAbilitiesKeepsTheStacks() {
    capStacks();
    shield.bench.kit.learn("blocking", "golemancy", AbilitySlot.SECOND, 1);

    shield.bench.kit.learn("blocking", "golemancy", AbilitySlot.FIRST, 0);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(ShieldAbility.Guard.MAX_STACKS);
  }

  @Test
  void quittingDropsTheStacks() {
    capStacks();

    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  @Test
  void aRestartDropsEveryonesStacks() {
    capStacks();

    shield.bench.restart();

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isZero();
  }

  /** Learns Iron Counter and blocks unstudied hits until the stacks reach the cap. */
  private void capStacks() {
    shield.ability(AbilitySlot.FIRST, 1, IronCounter.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);
    for (int hit = 0; hit < ShieldAbility.Guard.MAX_STACKS + 1; hit++) {
      shield.blocked(attacker, 3D);
    }
    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(ShieldAbility.Guard.MAX_STACKS);
  }
}
