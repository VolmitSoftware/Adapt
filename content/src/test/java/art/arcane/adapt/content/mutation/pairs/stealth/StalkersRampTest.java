package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.AdaptPorts;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Stealth leading Hunter, first ability: Stalker's Ramp seeds Apex Predator's ramp from an unseen hit and carries it. */
class StalkersRampTest {
  private static final int APEX_LEVEL = 2;
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;

  private final art.arcane.adapt.engine.fx.ViewerGlowPort glow = mock(art.arcane.adapt.engine.fx.ViewerGlowPort.class);
  private SignatureBench bench;
  private ApexPredator apex;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class));
    when(glow.isAvailable()).thenReturn(true);
    AdaptPorts.install(art.arcane.adapt.engine.fx.ViewerGlowPort.class, glow);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(art.arcane.adapt.engine.fx.ViewerGlowPort.class);
    bench.close();
  }

  @Test
  void anUnseenHitSeedsThreeQuartersOfTheCapAtTheFirstLevel() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "hunter", AbilitySlot.FIRST, StalkersRamp.class)).isNotNull();
    int seeded = (int) Math.round(apex.getRampCap(APEX_LEVEL) * 0.75D);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage())
        .isCloseTo(plain * focus(seeded), within(1.0E-9D));
  }

  @Test
  void theTopLevelSeedsTheFullRamp() {
    double plain = plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 3);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage())
        .isCloseTo(plain * focus(apex.getRampCap(APEX_LEVEL)), within(1.0E-9D));
  }

  @Test
  void theRampCarriesToTheNextTargetInsideTheWindow() {
    plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 3);
    int cap = apex.getRampCap(APEX_LEVEL);
    bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false);
    bench.player.removeEffect(INVISIBILITY);

    double carried = bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage();

    assertThat(carried).isCloseTo(4D * focus(cap), within(1.0E-9D));
  }

  @Test
  void theRampRestartsOnceTheWindowHasPassed() {
    plain();
    bench.kit.learn("stealth", "hunter", AbilitySlot.FIRST, 3);
    StalkersRamp ramp = bench.handler("stealth", "hunter", AbilitySlot.FIRST, StalkersRamp.class);
    ramp.getConfig().carryMillisByLevel = new long[]{1L, 1L, 1L};
    bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false);
    bench.player.removeEffect(INVISIBILITY);
    sleep(40L);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 4D, false).damage()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aHigherLevelCarriesLonger() {
    bench.ability("stealth", "hunter", AbilitySlot.FIRST, 1);
    StalkersRamp ramp = bench.handler("stealth", "hunter", AbilitySlot.FIRST, StalkersRamp.class);

    assertThat(StalkersRamp.byLevel(ramp.getConfig().carryMillisByLevel, 1)).isEqualTo(7000L);
    assertThat(StalkersRamp.byLevel(ramp.getConfig().carryMillisByLevel, 2)).isEqualTo(11000L);
    assertThat(StalkersRamp.byLevel(ramp.getConfig().carryMillisByLevel, 3)).isEqualTo(15000L);
    assertThat(StalkersRamp.byLevel(ramp.getConfig().seedByLevel, 1)).isEqualTo(0.75D);
  }

  @Test
  void anUnseenHitOutlinesTheTargetForTenSecondsForYouAlone() {
    bench.ability("stealth", "hunter", AbilitySlot.FIRST, 1);
    bench.upgrade("hunter", ApexPredator.class, APEX_LEVEL);
    PairTests.unseen(bench);
    StealthPairMob mob = PairTests.mob(bench);

    bench.kit.hit(bench.player, mob, 4D, false);

    verify(glow).setFor(any(), eq(mob), eq(bench.player), any(), eq(200));
    assertThat(mob.hasEffect(Id.minecraft("glowing"))).as("public glow").isFalse();
  }

  @Test
  void aSeenHitStartsNoRampAndNoOutline() {
    bench.ability("stealth", "hunter", AbilitySlot.FIRST, 3);
    apex = bench.upgrade("hunter", ApexPredator.class, APEX_LEVEL);
    StealthPairMob mob = PairTests.mob(bench);

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
    verify(glow, never()).setFor(any(), any(), any(), any(), eq(200));
  }

  private static void sleep(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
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
