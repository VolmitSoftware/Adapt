package art.arcane.adapt.engine.xp;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.util.config.TomlCodec;
import art.arcane.volmlib.util.math.M;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

class MobOriginTest {
  private static final FakeWorld WORLD = new FakeWorld("world");

  @Test
  void farmReasonsAreFarmedAndNaturalSpawnsAreNot() {
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.SPAWNER)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.BUCKET)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.BREEDING)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.NETHER_PORTAL)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.NATURAL)).isFalse();
  }

  @Test
  void trialSpawnerMobsAreFarmed() {
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.TRIAL_SPAWNER)).isTrue();
  }

  @Test
  void playerBuiltWithersAreFarmed() {
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.BUILD_WITHER)).isTrue();
  }

  @Test
  void spawnedMobKillsAreNotRewardedByDefault() throws Exception {
    assertThat(new AdaptConfig().isRewardSpawnedMobKills()).isFalse();
    AdaptConfig previous = install(TomlCodec.fromToml("rewardSpawnedMobKills = false\n", AdaptConfig.class));
    try {
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.SPAWNER))).isTrue();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.SPAWNER_EGG))).isTrue();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.TRIAL_SPAWNER))).isTrue();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.NATURAL))).isFalse();
    } finally {
      install(previous);
    }
  }

  @Test
  void rewardingSpawnedMobKillsTreatsThemAsNatural() throws Exception {
    AdaptConfig previous = install(TomlCodec.fromToml("rewardSpawnedMobKills = true\n", AdaptConfig.class));
    try {
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.SPAWNER))).isFalse();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.SPAWNER_EGG))).isFalse();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, spawned(CreatureSpawnEvent.Reason.NATURAL))).isFalse();
    } finally {
      install(previous);
    }
  }

  @Test
  void potionReinforcementAndInfestationSpawnsAreFarmed() {
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.POTION_EFFECT)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.REINFORCEMENTS)).isTrue();
    assertThat(MobOrigin.isFarmedReason(CreatureSpawnEvent.Reason.SILVERFISH_BLOCK)).isTrue();
  }

  @Test
  void mobsConvertedOrSplitFromAFarmedMobAreFarmed() throws Exception {
    AdaptConfig previous = install(TomlCodec.fromToml("rewardSpawnedMobKills = false\n", AdaptConfig.class));
    try {
      XpProvenanceListener listener = new XpProvenanceListener();
      FakeLiving spawnerZombie = spawned(CreatureSpawnEvent.Reason.SPAWNER);
      FakeLiving naturalZombie = spawned(CreatureSpawnEvent.Reason.NATURAL);
      FakeLiving farmedDrowned = mob("drowned");
      FakeLiving naturalDrowned = mob("drowned");
      FakeLiving farmedSlime = spawned(CreatureSpawnEvent.Reason.SPAWNER);
      FakeLiving splitSlime = mob("slime");

      listener.on(new CreatureSpawnEvent(farmedDrowned, farmedDrowned.location(), CreatureSpawnEvent.Reason.DROWNED, spawnerZombie));
      listener.on(new CreatureSpawnEvent(naturalDrowned, naturalDrowned.location(), CreatureSpawnEvent.Reason.DROWNED, naturalZombie));
      listener.on(new CreatureSpawnEvent(splitSlime, splitSlime.location(), CreatureSpawnEvent.Reason.SLIME_SPLIT, farmedSlime));

      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, farmedDrowned)).isTrue();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, splitSlime)).isTrue();
      assertThat(MobOrigin.isFarmed(XpTuning.GLOBAL, naturalDrowned)).isFalse();
    } finally {
      install(previous);
    }
  }

  @Test
  void aPlayerVictimPaysTheSameKillerOnlyOncePerWindow() {
    FakePlayer killer = new FakePlayer("Killer", new Loc(WORLD, 0D, 64D, 0D));
    FakePlayer other = new FakePlayer("Other", new Loc(WORLD, 0D, 64D, 0D));
    FakePlayer victim = new FakePlayer("Victim", new Loc(WORLD, 0D, 64D, 0D));
    try (MockedStatic<M> clock = mockStatic(M.class)) {
      clock.when(M::ms).thenReturn(1_000_000L);
      victim.setDead(true);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, victim)).isTrue();
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, victim)).isTrue();

      clock.when(M::ms).thenReturn(1_030_000L);
      victim.setDead(false);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, victim)).isTrue();
      victim.setDead(true);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, victim)).isFalse();
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, other, victim)).isTrue();

      clock.when(M::ms).thenReturn(1_600_000L);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, victim)).isTrue();
    }
  }

  @Test
  void mobVictimsAreNotLimitedPerKiller() {
    FakePlayer killer = new FakePlayer("Killer", new Loc(WORLD, 0D, 64D, 0D));
    FakeLiving zombie = mob("zombie");
    zombie.setDead(true);
    try (MockedStatic<M> clock = mockStatic(M.class)) {
      clock.when(M::ms).thenReturn(1_000_000L);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, zombie)).isTrue();
      clock.when(M::ms).thenReturn(1_030_000L);
      assertThat(MobOrigin.paysKillReward(XpTuning.GLOBAL, killer, zombie)).isTrue();
    }
  }

  private static FakeLiving mob(String type) {
    return new FakeLiving(Id.minecraft(type), new Loc(WORLD, 0D, 64D, 0D));
  }

  private static FakeLiving spawned(CreatureSpawnEvent.Reason reason) {
    FakeLiving mob = new FakeLiving(Id.minecraft("zombie"), new Loc(WORLD, 0D, 64D, 0D));
    MobOrigin.record(mob, reason);
    return mob;
  }

  private static AdaptConfig install(AdaptConfig config) throws ReflectiveOperationException {
    Field field = AdaptConfig.class.getDeclaredField("config");
    field.setAccessible(true);
    AdaptConfig previous = (AdaptConfig) field.get(null);
    field.set(null, config);
    return previous;
  }
}
