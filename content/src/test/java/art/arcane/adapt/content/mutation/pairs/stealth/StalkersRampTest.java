package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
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

/** Stealth leading Hunter, first ability: Stalker's Ramp seeds the ramp of Apex Predator, which stands in for Predator Focus. */
class StalkersRampTest {
  @TempDir
  Path data;

  private static final int APEX_LEVEL = 2;

  private SignatureBench bench;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitSeedsTheFocusRampHalfWayUpAtTheFirstLevel() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.FIRST, StalkersRamp.class)).isNotNull();
    StealthPairMob mob = PairTests.mob(bench);
    int seeded = Math.max(1, (int) Math.round(apex.getRampCap(APEX_LEVEL) * 0.5D));

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isCloseTo(plain * focus(seeded), within(1.0E-9D));
    assertThat(mob.hasEffect(Id.minecraft("glowing"))).as("public glow").isFalse();
  }

  @Test
  void laterHitsClimbTheOneFocusRampInsteadOfStackingASecond() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 1);
    StealthPairMob mob = PairTests.mob(bench);
    int seeded = Math.max(1, (int) Math.round(apex.getRampCap(APEX_LEVEL) * 0.5D));

    bench.kit.hit(bench.player, mob, 4D, false);

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage())
        .isCloseTo(plain * focus(Math.min(apex.getRampCap(APEX_LEVEL), seeded + 1)), within(1.0E-9D));
  }

  @Test
  void theTopLevelSeedsTheFullRamp() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 3);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage())
        .isCloseTo(plain * focus(apex.getRampCap(APEX_LEVEL)), within(1.0E-9D));
  }

  @Test
  void aSeenHitStartsNoRamp() {
    bench.ability("stealth", "hunter", AbilitySlot.FIRST, 3);
    apex = bench.upgrade("hunter", ApexPredator.class, APEX_LEVEL);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage()).isEqualTo(4D);
  }

  /** Apex Predator's multiplier at {@code stacks}. */
  private double focus(int stacks) {
    return HunterRamp.damageMultiplier(stacks, apex.getPerStackBonus(APEX_LEVEL));
  }

  /** An unseen hit's damage for a mutated player who has not learned the ability. */
  private double plain() {
    bench.kit.mutate("stealth", "hunter");
    apex = bench.upgrade("hunter", ApexPredator.class, APEX_LEVEL);
    PairTests.unseen(bench);
    return bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage();
  }
}
