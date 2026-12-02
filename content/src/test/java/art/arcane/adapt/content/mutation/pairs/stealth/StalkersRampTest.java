package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Hunter, first ability: Stalker's Ramp starts a damage ramp from an ambush. */
class StalkersRampTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitStartsTheRampHalfWayUpAtTheFirstLevel() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.FIRST, StalkersRamp.class)).isNotNull();
    StealthPairMob mob = PairTests.mob(bench);

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isCloseTo(plain * 1.21D, within(1.0E-9D));
    assertThat(mob.hasEffect(Id.minecraft("glowing"))).as("public glow").isFalse();
  }

  @Test
  void theTopLevelStartsTheRampFull() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 3);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage())
        .isCloseTo(plain * 1.42D, within(1.0E-9D));
  }

  @Test
  void aSeenHitStartsNoRamp() {
    bench.ability("stealth", "hunter", AbilitySlot.FIRST, 3);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage()).isEqualTo(4D);
  }

  /** An unseen hit's damage for a mutated player who has not learned the ability. */
  private double plain() {
    bench.kit.mutate("stealth", "hunter");
    PairTests.unseen(bench);
    return bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage();
  }
}
