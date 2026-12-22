package art.arcane.adapt.content.adaptation.chronos.upgraded;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.chronos.ChronosHourglassGuard;
import art.arcane.adapt.content.adaptation.chronos.ChronosRecallHistory;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.engine.mutation.SkillMutations;
import art.arcane.adapt.engine.skill.SkillHost;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The hooks the Chronos upgrades offer the pair abilities. */
class ChronosUpgradeHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Lord", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class, SkillStealth.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    profile.getData().setMasterXp(1_000_000D);
    for (String skill : List.of("chronos", "stealth")) {
      PlayerSkillLine line = profile.getData().getSkillLine(skill);
      line.setXp(XP.getXpForLevel(20) + 1D);
      line.settleWithoutRewards();
    }
    assertThat(SkillMutations.mutate(profile.getData(), registry.getSkill("chronos"), registry.getSkill("stealth"), "Lord"))
        .isEqualTo(SkillMutations.Result.MUTATED);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void reducingTheRewindChargeStopsAtTheFloorAndReportsWhatItTook() {
    SecondChance chance = upgrade(SecondChance.class);
    long now = System.currentTimeMillis();
    assertThat(chance.reduceCooldown(player, 10_000L)).isZero();
    assertThat(ChronosHourglassGuard.DEATH_SAVE.activate(player, now, 60_000L)).isTrue();

    assertThat(chance.reduceCooldown(player, 10_000L)).isEqualTo(10_000L);
    long left = ChronosHourglassGuard.DEATH_SAVE.remaining(player, System.currentTimeMillis());
    assertThat(left).isBetween(49_000L, 50_000L);
    long taken = chance.reduceCooldown(player, 100_000L, 20_000L);
    assertThat(taken).isBetween(29_000L, 30_000L);
    assertThat(ChronosHourglassGuard.DEATH_SAVE.remaining(player, System.currentTimeMillis())).isBetween(19_000L, 20_000L);
    assertThat(chance.reduceCooldown(player, 5_000L, 30_000L)).isZero();
  }

  @Test
  void lowestHealthReadsTheRewoundWindow() {
    SecondChance chance = upgrade(SecondChance.class);
    player.setHealth(20D);
    chance.history.capture(player, 0L, 60_000L);
    player.setHealth(6D);
    chance.history.capture(player, 0L, 60_000L);
    player.setHealth(14D);

    assertThat(chance.lowestHealth(player, 0L, Long.MAX_VALUE)).isCloseTo(0.3D, within(1.0E-9D));
    assertThat(chance.lowestHealth(player, Long.MAX_VALUE - 1L, Long.MAX_VALUE)).isCloseTo(0.7D, within(1.0E-9D));
  }

  @Test
  void restorePutsThePlayerBackAsTheRewindDoes() {
    SecondChance chance = upgrade(SecondChance.class);
    player.setHealth(8D);
    ChronosRecallHistory.Snapshot mark = ChronosRecallHistory.snapshotFromPlayer(player, System.currentTimeMillis());
    player.teleport(new Loc(platform.world(), 9.5D, 61D, 0.5D), TeleportCause.PLUGIN);
    player.setHealth(20D);

    chance.restore(player, mark);
    platform.scheduler().advance(1);

    assertThat(player.location().x()).isEqualTo(0.5D);
    assertThat(player.health()).isEqualTo(8D);
  }

  @Test
  void fieldListenersHearEachPulseAndTheClose() throws Exception {
    FrozenMoment moment = upgrade(FrozenMoment.class);
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(12.5D, 61D, 0.5D)));
    List<Integer> pulses = new CopyOnWriteArrayList<>();
    List<UUID> closed = new CopyOnWriteArrayList<>();
    FrozenMoment.listen(Id.adapt("test/field_hooks"), new FrozenMoment.FieldListener() {
      @Override
      public void opened(PlayerRef owner, int level, Loc center, double radius, int ticks) {
      }

      @Override
      public void tick(PlayerRef owner, Loc center, double radius, List<LivingRef> inside) {
        if (owner.uuid().equals(player.uuid())) {
          pulses.add(inside.size());
          assertThat(inside).extracting(LivingRef::uuid).contains(zombie.uuid()).doesNotContain(player.uuid());
        }
      }

      @Override
      public void closed(PlayerRef owner) {
        closed.add(owner.uuid());
      }
    });
    Method land = FrozenMoment.class.getDeclaredMethod("land", UUID.class, int.class, Loc.class);
    land.setAccessible(true);

    land.invoke(moment, player.uuid(), 1, at(10.5D, 61D, 0.5D));
    moment.onTick();
    platform.scheduler().advance(1);

    assertThat(pulses).containsExactly(1);
    assertThat(moment.insideOwnField(player, zombie)).isTrue();
    FakeLiving far = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(60.5D, 61D, 0.5D)));
    assertThat(moment.insideOwnField(player, far)).isFalse();

    moment.stasis.quit(player);
    moment.onTick();

    assertThat(closed).containsExactly(player.uuid());
  }

  @Test
  void shorteningTheThrowTakesTimeOffTheShardCooldown() throws Exception {
    FrozenMoment moment = upgrade(FrozenMoment.class);
    Field field = FrozenMoment.class.getDeclaredField("throwCooldowns");
    field.setAccessible(true);
    Cooldowns throwCooldowns = (Cooldowns) field.get(moment);
    throwCooldowns.mark(player.uuid(), 15_000L);

    moment.shortenThrow(player.uuid(), 5_000L);

    assertThat(throwCooldowns.remaining(player.uuid(), 15_000L)).isBetween(9_000L, 10_000L);
    moment.shortenThrow(player.uuid(), 60_000L);
    assertThat(throwCooldowns.isReady(player.uuid(), 15_000L)).isTrue();
  }

  @Test
  void aFreezeHoldsCreaturesButNeverPlayers() {
    FrozenMoment moment = upgrade(FrozenMoment.class);
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(3.5D, 61D, 0.5D)));
    zombie.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.25D);
    zombie.setVelocity(new Vec3(0.3D, 0D, 0D));
    FakePlayer other = platform.player("Other", 4.5D, 61D, 0.5D);

    assertThat(moment.freeze(player, zombie, 2_000L)).isTrue();
    assertThat(zombie.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(zombie.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(0.25D);
    assertThat(moment.freeze(player, other, 2_000L)).isFalse();
  }

  @Test
  void enemyShotsAlongTheLineHangAndResume() {
    FrozenMoment moment = upgrade(FrozenMoment.class);
    FakeLiving skeleton = platform.world().add(new FakeLiving(Id.minecraft("skeleton"), at(12.5D, 61D, 0.5D)));
    FakeProjectile enemy = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(3.5D, 61.5D, 0.5D)));
    enemy.setShooter(skeleton);
    enemy.setVelocity(new Vec3(-1D, 0D, 0D));
    FakeProjectile own = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(4.5D, 61.5D, 0.5D)));
    own.setShooter(player);
    own.setVelocity(new Vec3(1D, 0D, 0D));

    assertThat(moment.holdProjectiles(player, at(0.5D, 61.5D, 0.5D), new Vec3(1D, 0D, 0D), 6D, 1_000L)).isTrue();
    assertThat(TemporalFreezeRegistry.isFrozen(enemy)).isTrue();
    assertThat(enemy.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(TemporalFreezeRegistry.isFrozen(own)).isFalse();

    platform.scheduler().advance(21);
    assertThat(TemporalFreezeRegistry.isFrozen(enemy)).isFalse();
  }

  @Test
  void stretchCapsAndSkipsHoldWhileSubscribed() {
    Subscription cap = TimeLord.capExtension((EffectInstance effect) -> effect.amplifier() > 0, 0.5D);
    Subscription skip = TimeLord.skipStretch((PlayerRef who, Id type) -> type.equals(Id.minecraft("speed")));
    try {
      assertThat(TimeLord.extensionCap(EffectInstance.of(Id.minecraft("speed"), 200, 1))).isEqualTo(0.5D);
      assertThat(TimeLord.extensionCap(EffectInstance.of(Id.minecraft("speed"), 200, 0))).isEqualTo(Double.MAX_VALUE);
      assertThat(TimeLord.skipped(player, Id.minecraft("speed"))).isTrue();
      assertThat(TimeLord.skipped(player, Id.minecraft("regeneration"))).isFalse();
    } finally {
      cap.cancel();
      skip.cancel();
    }
    assertThat(TimeLord.extensionCap(EffectInstance.of(Id.minecraft("speed"), 200, 1))).isEqualTo(Double.MAX_VALUE);
    assertThat(TimeLord.skipped(player, Id.minecraft("speed"))).isFalse();
  }

  @Test
  void timeLordSpendsOnlyTheWholeSecondsTheBottlesHold() {
    TimeLord lord = upgrade(TimeLord.class);
    player.inventory().setMainHand(ChronoTimeBottle.withStoredSeconds(10.5D));

    assertThat(lord.spendBottleSeconds(player, 20)).isEqualTo(10);
    assertThat(ChronoTimeBottle.getStoredSeconds(player.inventory().mainHand())).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(lord.spendBottleSeconds(player, 3)).isZero();
  }

  private Loc at(double x, double y, double z) {
    return new Loc(platform.world(), x, y, z);
  }

  private <U extends Adaptation<?>> U upgrade(Class<U> type) {
    U upgrade = SkillHost.of(registry.getSkill("chronos")).getUpgrades().stream()
        .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("chronos").setAdaptation(upgrade, 1);
    return upgrade;
  }
}
