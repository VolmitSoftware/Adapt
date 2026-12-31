package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.api.content.SkillConfig;
import art.arcane.adapt.api.xp.XpAward;
import art.arcane.adapt.engine.world.PlayerSkillLine.RewardStalenessState;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.engine.xp.XpReceipt;
import art.arcane.adapt.engine.xp.XpTuning;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class PlayerSkillLinePressureTest extends AdaptTestBase {
  private static final long NOW = 1_000_000L;

  @Test
  void firstSuccessfulAwardKeepsItsAcceptedValueBeforeRecordingPressure() {
    AdaptConfig.XpEarningLimits limits = AdaptConfig.get().getXpEarningLimits();
    double smaller = Math.min(limits.getSkillBurstXp(), Math.min(limits.getPlayerBurstXp(), limits.getAbsoluteBurstXp())) / 100D;
    double larger = smaller * 10D;
    XpReceipt firstSmall = awardFresh(smaller);
    XpReceipt firstLarge = awardFresh(larger);
    assertThat(firstSmall.eligible()).isEqualTo(smaller);
    assertThat(firstLarge.eligible()).isEqualTo(larger);
    assertThat(firstSmall.credited()).isEqualTo(smaller);
    assertThat(firstLarge.credited()).isEqualTo(firstSmall.credited() * 10D);
  }

  @Test
  void eachSuccessfulActionDampensLaterActionsWithoutDiscountingItself() throws Exception {
    PlayerSkillLine line = new PlayerSkillLine();
    assertThat(price(line, 10D, "mining:stone", NOW)).isEqualTo(1D);
    double firstPressure = line.getSkillStaleness().getPressure();
    assertThat(firstPressure).isPositive();
    double second = price(line, 10D, "mining:stone", NOW);
    double third = price(line, 10D, "mining:stone", NOW);
    assertThat(second).isGreaterThan(0D).isLessThan(1D);
    assertThat(third).isGreaterThan(0D).isLessThan(second);
    assertThat(line.getSkillStaleness().getPressure()).isCloseTo(firstPressure * 3D, within(0.000001D));
  }

  @Test
  void rapidlySwitchingSkillsCannotRecoverPressureWithoutElapsedTime() throws Exception {
    PlayerData profile = new PlayerData();
    FixedClockSkillLine mining = new FixedClockSkillLine("mining");
    FixedClockSkillLine crafting = new FixedClockSkillLine("crafting");
    profile.getSkillLines().put("adapt:mining", mining);
    profile.getSkillLines().put("adapt:crafting", crafting);
    for (int index = 0; index < 20; index++) {
      price(mining, 10D, "mining:stone", NOW);
    }
    double skillPressure = mining.getSkillStaleness().getPressure();
    double activityPressure = mining.getActivityStaleness().get("mining:stone").getPressure();
    for (int index = 0; index < 100; index++) {
      profile.noteActivity("mining");
      profile.noteActivity("crafting");
    }
    assertThat(mining.getSkillStaleness().getPressure()).isEqualTo(skillPressure);
    assertThat(mining.getActivityStaleness().get("mining:stone").getPressure()).isEqualTo(activityPressure);
  }

  @Test
  void recoveryUsesIndividualActivityClocksAndReturnsPreDecaySkillPressure() {
    PlayerSkillLine line = new PlayerSkillLine();
    AdaptConfig.FarmPrevention prevention = AdaptConfig.get().getFarmPrevention();
    line.setSkillStaleness(pressure(40D, NOW - 900L, NOW - 800L));
    for (int index = 0; index < 100; index++) {
      long award = index % 10 == 0 ? NOW - 50L : NOW - 700L;
      line.getActivityStaleness().put("source-" + index, pressure(index, award, NOW - 500L));
    }
    RewardStalenessState first = pressure(3D, 0L, 0L);
    RewardStalenessState future = pressure(7D, NOW + 100L, NOW - 200L);
    line.getActivityStaleness().put("first", first);
    line.getActivityStaleness().put("future", future);

    assertThat(line.recoverStaleness(NOW)).isEqualTo(40D);
    assertThat(line.getSkillStaleness().getPressure())
        .isEqualTo(40D * Math.exp(-800D / prevention.getSkillRecoveryMillis()));
    assertThat(line.getSkillStaleness().getLastDecayAt()).isEqualTo(NOW);
    for (int index = 0; index < 100; index++) {
      RewardStalenessState activity = line.getActivityStaleness().get("source-" + index);
      long elapsed = index % 10 == 0 ? 50L : 500L;
      assertThat(activity.getPressure())
          .isEqualTo(index * Math.exp(-(double) elapsed / prevention.getActivityRecoveryMillis()));
      assertThat(activity.getLastAwardAt()).isEqualTo(index % 10 == 0 ? NOW - 50L : NOW - 700L);
      assertThat(activity.getLastDecayAt()).isEqualTo(NOW);
    }
    assertThat(first).isEqualTo(pressure(3D, 0L, NOW));
    assertThat(future).isEqualTo(pressure(7D, NOW + 100L, NOW - 200L));
    assertThat(line.recoverStaleness(NOW)).isZero();
    assertThat(line.recoverStaleness(NOW - 1L)).isZero();
    assertThat(first).isEqualTo(pressure(3D, 0L, NOW));
  }

  @Test
  void disabledFreshnessResetsMonotonyWithoutDecayingStoredPressure() {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine("test:disabled-freshness");
    line.setMonotonyCounter(10);
    line.setMonotonyMultiplier(0.25D);
    line.setSkillStaleness(pressure(40D, NOW - 500L, 0L));
    line.getActivityStaleness().put("stone", pressure(3D, NOW - 100L, 0L));
    SkillConfig config = new SkillConfig();
    config.xpProtections.freshness = "off";
    XpTuning tuning = XpTuning.apply(line.getLine(), config);
    try {
      assertThat(line.recoverStaleness(NOW)).isZero();
      assertThat(line.getMonotonyCounter()).isZero();
      assertThat(line.getMonotonyMultiplier()).isEqualTo(1D);
      assertThat(line.getSkillStaleness()).isEqualTo(pressure(40D, NOW - 500L, 0L));
      assertThat(line.getActivityStaleness().get("stone")).isEqualTo(pressure(3D, NOW - 100L, 0L));
    } finally {
      XpTuning.forget(line.getLine(), tuning);
    }
  }

  @Test
  void anIdleIntervalRecoversThePriceBeforeTheNextActionAddsPressure() throws Exception {
    PlayerSkillLine rested = new PlayerSkillLine();
    PlayerSkillLine active = new PlayerSkillLine();
    for (int index = 0; index < 20; index++) {
      price(rested, 10D, "mining:stone", NOW);
      price(active, 10D, "mining:stone", NOW);
    }
    AdaptConfig.FarmPrevention prevention = AdaptConfig.get().getFarmPrevention();
    long recovery = Math.max(prevention.getSkillRecoveryMillis(), prevention.getActivityRecoveryMillis());
    double uninterrupted = price(active, 10D, "mining:stone", NOW);
    double afterRecovery = price(rested, 10D, "mining:stone", NOW + recovery);
    assertThat(afterRecovery).isGreaterThan(uninterrupted).isLessThan(1D);
    assertThat(rested.getSkillStaleness().getLastAwardAt()).isEqualTo(NOW + recovery);
  }

  private static RewardStalenessState pressure(double pressure, long award, long decay) {
    RewardStalenessState state = new RewardStalenessState();
    state.setPressure(pressure);
    state.setLastAwardAt(award);
    state.setLastDecayAt(decay);
    return state;
  }

  private XpReceipt awardFresh(double amount) {
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine("adapt:mining");
    XpReceipt receipt = line.award(null, XpAward.gameplay(amount, "mining:stone"), amount, new XpEarnings());
    assertThat(line.getSkillStaleness().getPressure()).isPositive();
    return receipt;
  }

  private double price(PlayerSkillLine line, double amount, String source, long now) throws Exception {
    Method method = PlayerSkillLine.class.getDeclaredMethod("computeStalenessMultiplier", double.class, String.class, long.class);
    method.setAccessible(true);
    return (double) method.invoke(line, amount, source, now);
  }

  private static final class FixedClockSkillLine extends PlayerSkillLine {
    private FixedClockSkillLine(String name) {
      setLine(name);
    }

    @Override
    public double recoverStaleness(long now) {
      return super.recoverStaleness(NOW);
    }
  }
}
