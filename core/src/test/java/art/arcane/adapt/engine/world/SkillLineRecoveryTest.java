package art.arcane.adapt.engine.world;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptTestBase;
import art.arcane.adapt.engine.world.PlayerSkillLine.RewardStalenessState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** A skill switch defers activity recovery. The values must match recovering every activity on every switch. */
class SkillLineRecoveryTest extends AdaptTestBase {
  private static final String MINING = "adapt:mining";
  private static final String CRAFTING = "adapt:crafting";
  private static final String SWORDS = "adapt:swords";
  private static final long START = 1_000_000_000L;
  private static final long[] RECOVERIES = {5_000L, 30_000L, 300_000L, 300_000L, 0L};

  private boolean shippedEnabled;
  private long shippedRecovery;

  @BeforeEach
  void rememberShippedSettings() {
    shippedEnabled = prevention().isEnabled();
    shippedRecovery = prevention().getActivityRecoveryMillis();
  }

  @AfterEach
  void restoreShippedSettings() throws ReflectiveOperationException {
    enabled(shippedEnabled);
    recovery(shippedRecovery);
  }

  @Test
  void switchesVisitActivitiesOnceAndASaveAppliesTheRest() throws Exception {
    PlayerData data = new PlayerData();
    CountedActivity[] mining = activities(data, MINING, 40D);
    CountedActivity[] crafting = activities(data, CRAFTING, 20D);
    data.getSkillLines().put(SWORDS, new SteppingLine(SWORDS));

    data.noteActivity(SWORDS);
    assertThat(data.getInspiredSkill()).isEqualTo(MINING);
    assertThat(writes(mining)).isEqualTo(mining.length);
    assertThat(writes(crafting)).isEqualTo(crafting.length);

    for (int index = 0; index < 500; index++) {
      data.noteActivity(MINING);
      data.noteActivity(CRAFTING);
      data.noteActivity(SWORDS);
    }
    assertThat(writes(mining)).isEqualTo(mining.length);
    assertThat(writes(crafting)).isEqualTo(crafting.length);

    data.capture(true);
    assertThat(writes(mining)).isEqualTo(2L * mining.length);
    data.capture(true);
    assertThat(writes(mining)).isEqualTo(2L * mining.length);
  }

  @Test
  void anAwardVisitsOnlyItsOwnActivity() throws Exception {
    PlayerData data = new PlayerData();
    CountedActivity[] mining = activities(data, MINING, 40D);
    SteppingLine line = (SteppingLine) data.getSkillLines().get(MINING);
    data.noteActivity(SWORDS);
    data.noteActivity(CRAFTING);

    price(line, 10D, "source-3", line.clock + 1_000L);

    for (int index = 0; index < mining.length; index++) {
      assertThat(mining[index].writes > 1).isEqualTo(index == 3);
    }
  }

  @Test
  void aNewRecoveryTimeCountsOnlyFromTheLastSwitchBeforeIt() throws Exception {
    PlayerSkillLine line = new PlayerSkillLine();
    stored(line).put("stone", activity(50D, START));
    recovery(300_000L);
    line.recoverStaleness(START + 20_000L);
    line.recoverStaleness(START + 60_000L);
    recovery(30_000L);
    line.recoverStaleness(START + 70_000L);
    line.recoverStaleness(START + 75_000L);

    RewardStalenessState stone = line.getActivityStaleness().get("stone");
    assertThat(stone.getPressure()).isCloseTo(50D * Math.exp(-60D / 300D) * Math.exp(-15D / 30D), within(1e-9D));
    assertThat(stone.getLastDecayAt()).isEqualTo(START + 75_000L);
    assertThat(stone.getLastAwardAt()).isEqualTo(START);
  }

  @Test
  void anActivityHeldByACallerKeepsFollowingEverySwitch() throws Exception {
    recovery(300_000L);
    PlayerSkillLine line = new PlayerSkillLine();
    stored(line).put("stone", activity(50D, START));
    line.recoverStaleness(START + 10_000L);
    line.recoverStaleness(START + 20_000L);

    RewardStalenessState held = line.getActivityStaleness().get("stone");
    assertThat(held.getLastDecayAt()).isEqualTo(START + 20_000L);

    line.recoverStaleness(START + 30_000L);
    assertThat(held.getLastDecayAt()).isEqualTo(START + 30_000L);
    line.recoverStaleness(START + 60_000L);
    assertThat(held.getLastDecayAt()).isEqualTo(START + 60_000L);
    assertThat(held.getPressure()).isCloseTo(50D * Math.exp(-60D / 300D), within(1e-9D));
  }

  @Test
  void randomHistoriesMatchVisitingEveryActivityOnEverySwitch() throws Exception {
    for (int seed = 0; seed < 150; seed++) {
      compareHistory(new Random(seed), "seed " + seed);
    }
  }

  private void compareHistory(Random random, String history) throws Exception {
    PlayerData data = new PlayerData();
    PlayerSkillLine line = new PlayerSkillLine();
    line.setLine(MINING);
    data.getSkillLines().put(MINING, line);
    PlayerSkillLine shared = new PlayerSkillLine();
    shared.setLine(MINING);
    shared.getActivityStaleness();
    EveryActivity expected = new EveryActivity();
    enabled(true);
    recovery(300_000L);
    long now = START;

    for (int step = 0; step < 400; step++) {
      now += elapsed(random);
      int action = random.nextInt(100);
      if (action < 45) {
        String source = "source-" + random.nextInt(12);
        double amount = random.nextDouble() * 400D;
        double paid = price(line, amount, source, now);
        assertThat(paid).as(history).isCloseTo(price(shared, amount, source, now), within(1e-9D));
        expected.award(source, amount, now);
      } else if (action < 90) {
        double inspired = line.recoverStaleness(now);
        assertThat(inspired).as(history).isEqualTo(shared.recoverStaleness(now));
        expected.recover(now);
      } else if (action < 94) {
        recovery(RECOVERIES[random.nextInt(RECOVERIES.length)]);
      } else if (action < 96) {
        enabled(!prevention().isEnabled());
      } else if (action < 98) {
        data = PlayerData.fromJson(data.toJson(true));
        line = data.getSkillLines().get(MINING);
      } else {
        PlayerData saved = PlayerData.fromJson(data.toJson(true));
        expected.matches(saved.getSkillLines().get(MINING).getActivityStaleness(), history);
      }
    }
    expected.matches(line.getActivityStaleness(), history);
  }

  /** Mostly play, sometimes a clock that steps back, sometimes a break long enough to forget old activities. */
  private static long elapsed(Random random) {
    int kind = random.nextInt(100);
    if (kind < 4) {
      return -random.nextInt(20_000);
    }
    return kind < 6 ? 1_900_000L : random.nextInt(8_000);
  }

  private static CountedActivity[] activities(PlayerData data, String skill, double skillPressure)
      throws ReflectiveOperationException {
    SteppingLine line = new SteppingLine(skill);
    line.setSkillStaleness(activity(skillPressure, START));
    CountedActivity[] activities = new CountedActivity[200];
    for (int index = 0; index < activities.length; index++) {
      activities[index] = new CountedActivity();
      activities[index].setPressure(index + 1D);
      activities[index].setLastAwardAt(START);
      activities[index].writes = 0;
      stored(line).put("source-" + index, activities[index]);
    }
    data.getSkillLines().put(skill, line);
    return activities;
  }

  /** The map itself: the getter would make the line visit every activity from then on. */
  @SuppressWarnings("unchecked")
  private static Map<String, RewardStalenessState> stored(PlayerSkillLine line) throws ReflectiveOperationException {
    Field field = PlayerSkillLine.class.getDeclaredField("activityStaleness");
    field.setAccessible(true);
    return (Map<String, RewardStalenessState>) field.get(line);
  }

  private static long writes(CountedActivity[] activities) {
    long writes = 0L;
    for (CountedActivity activity : activities) {
      writes += activity.writes;
    }
    return writes;
  }

  private static RewardStalenessState activity(double pressure, long award) {
    RewardStalenessState state = new RewardStalenessState();
    state.setPressure(pressure);
    state.setLastAwardAt(award);
    return state;
  }

  private static double price(PlayerSkillLine line, double amount, String source, long now) throws ReflectiveOperationException {
    Method method = PlayerSkillLine.class.getDeclaredMethod("computeStalenessMultiplier", double.class, String.class, long.class);
    method.setAccessible(true);
    return (double) method.invoke(line, amount, source, now);
  }

  private static AdaptConfig.FarmPrevention prevention() {
    return AdaptConfig.get().getFarmPrevention();
  }

  private static void enabled(boolean enabled) throws ReflectiveOperationException {
    setting("enabled").setBoolean(prevention(), enabled);
  }

  private static void recovery(long millis) throws ReflectiveOperationException {
    setting("activityRecoveryMillis").setLong(prevention(), millis);
  }

  private static Field setting(String name) throws NoSuchFieldException {
    Field field = AdaptConfig.FarmPrevention.class.getDeclaredField(name);
    field.setAccessible(true);
    return field;
  }

  private static final class CountedActivity extends RewardStalenessState {
    private int writes;

    @Override
    public void setPressure(double pressure) {
      writes++;
      super.setPressure(pressure);
    }
  }

  /** Runs each switch 50 ms after the one before it instead of at the system time. */
  private static final class SteppingLine extends PlayerSkillLine {
    private long clock = START;

    private SteppingLine(String name) {
      setLine(name);
    }

    @Override
    public double recoverStaleness(long now) {
      clock += 50L;
      return super.recoverStaleness(clock);
    }
  }

  /** Visits every activity on every switch. */
  private static final class EveryActivity {
    private final Map<String, RewardStalenessState> activities = new HashMap<>();
    private long cleanedAt;

    private void recover(long now) {
      if (!prevention().isEnabled()) {
        return;
      }
      for (RewardStalenessState activity : activities.values()) {
        decay(activity, now);
      }
    }

    private void award(String source, double amount, long now) {
      AdaptConfig.FarmPrevention prevention = prevention();
      if (!prevention.isEnabled() || amount <= 0D) {
        return;
      }
      if (now - cleanedAt >= 15_000L) {
        activities.values().removeIf(activity -> activity.getLastAwardAt() > 0L
            && now - activity.getLastAwardAt() > prevention.getActivityStateTtlMillis());
        cleanedAt = now;
      }
      RewardStalenessState activity = activities.computeIfAbsent(source, ignored -> new RewardStalenessState());
      decay(activity, now);
      activity.setPressure(activity.getPressure() + prevention.getActivityBasePressure()
          + amount * prevention.getActivityXpPressure());
      activity.setLastAwardAt(Math.max(activity.getLastAwardAt(), now));
    }

    private static void decay(RewardStalenessState activity, long now) {
      long recovery = prevention().getActivityRecoveryMillis();
      if (recovery <= 0L) {
        return;
      }
      long last = Math.max(activity.getLastAwardAt(), activity.getLastDecayAt());
      if (last <= 0L) {
        activity.setLastDecayAt(now);
      } else if (now > last) {
        activity.setPressure(activity.getPressure() * Math.exp(-(double) (now - last) / recovery));
        activity.setLastDecayAt(now);
      }
    }

    private void matches(Map<String, RewardStalenessState> actual, String history) {
      assertThat(actual.keySet()).as(history).isEqualTo(activities.keySet());
      for (Map.Entry<String, RewardStalenessState> entry : activities.entrySet()) {
        RewardStalenessState expected = entry.getValue();
        RewardStalenessState found = actual.get(entry.getKey());
        assertThat(found.getPressure()).as(history).isCloseTo(expected.getPressure(), within(1e-9D));
        assertThat(found.getLastAwardAt()).as(history).isEqualTo(expected.getLastAwardAt());
        assertThat(found.getLastDecayAt()).as(history).isEqualTo(expected.getLastDecayAt());
      }
    }
  }
}
