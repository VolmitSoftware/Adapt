package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.decoy.Decoy;
import art.arcane.adapt.api.decoy.DecoyPort;
import art.arcane.adapt.api.decoy.DecoySpec;
import art.arcane.adapt.api.fx.StoppedTime;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.world.TimePort;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The hooks Chronos offers the pair abilities, driven through the testkit. */
class ChronosHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Keeper", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(DecoyPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void eraseTakesTheNewestDebtFirstAndReturnsWhatItRemoved() {
    ChronosBorrowedTime borrowed = adaptation(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    Deque<ChronosDebt.DeferredDamage> queue = new ConcurrentLinkedDeque<>();
    queue.add(new ChronosDebt.DeferredDamage(1D, 4));
    queue.add(new ChronosDebt.DeferredDamage(0.5D, 2));
    borrowed.debt.deferred.put(player.uuid(), queue);

    assertThat(borrowed.debt.erase(player.uuid(), 2D)).isCloseTo(2D, within(1.0E-9D));
    assertThat(borrowed.debt.owed(player.uuid())).isCloseTo(3D, within(1.0E-9D));
    assertThat(borrowed.debt.deferred.get(player.uuid())).hasSize(1);

    assertThat(borrowed.debt.erase(player.uuid(), 10D)).isCloseTo(3D, within(1.0E-9D));
    assertThat(borrowed.debt.deferred).doesNotContainKey(player.uuid());
    assertThat(borrowed.debt.erase(player.uuid(), 1D)).isZero();
  }

  @Test
  void aPulseRedirectSparesThePlayerOnlyThePulsesItTakes() {
    Subscription redirect = ChronosDebt.redirectPulse((PlayerRef who, double pulse) -> pulse > 1D);
    try {
      assertThat(ChronosDebt.redirected(player, 2D)).isTrue();
      assertThat(ChronosDebt.redirected(player, 0.5D)).isFalse();
    } finally {
      redirect.cancel();
    }
    assertThat(ChronosDebt.redirected(player, 2D)).isFalse();
  }

  @Test
  void pulseSplittersTakeTheirShareButNeverAddDamage() {
    Subscription half = ChronosBorrowedTime.onPulse((PlayerRef who, double damage) -> damage / 2D);
    Subscription greedy = ChronosBorrowedTime.onPulse((PlayerRef who, double damage) -> damage * 10D);
    try {
      assertThat(ChronosBorrowedTime.splitPulse(player, 4D)).isCloseTo(2D, within(1.0E-9D));
    } finally {
      half.cancel();
      greedy.cancel();
    }
    assertThat(ChronosBorrowedTime.splitPulse(player, 4D)).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void borrowedTimeSharesNothingBelowLevelOneAndItsLevelShareAbove() {
    ChronosBorrowedTime borrowed = adaptation(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);

    assertThat(borrowed.share(player, 0)).isZero();
    assertThat(borrowed.share(player, 1)).isCloseTo(0.16D, within(1.0E-9D));
    assertThat(borrowed.share(player, 3)).isGreaterThan(borrowed.share(player, 1));
  }

  @Test
  void dejaVuRemembersTheLastCauseAndASkippedHitKeepsItsDamage() {
    ChronosDejaVu dejaVu = learn(ChronosDejaVu.ID, ChronosDejaVu.class);
    adapt.post(fall());

    assertThat(dejaVu.remembers(player, DamageCause.FALL, System.currentTimeMillis())).isTrue();
    assertThat(dejaVu.remembers(player, DamageCause.LAVA, System.currentTimeMillis())).isFalse();

    EntityDamageEvent skipped = fall();
    ChronosDejaVu.skip(skipped);
    assertThat(adapt.post(skipped).damage()).isEqualTo(4D);
    assertThat(adapt.post(fall()).damage()).isLessThan(4D);
  }

  @Test
  void aPathFieldIsOneOfTheOwnersFieldsAndCoversItsWholeLength() {
    ChronosStasis stasis = stasis(-1);
    long now = System.currentTimeMillis();
    List<ChronosStasis.StasisBubble> path = stasis.openPath(player,
        List.of(at(0.5D, 61D, 0.5D), at(10.5D, 61D, 0.5D)), 3D, now, now + 5000L);

    assertThat(path).hasSize(5);
    assertThat(stasis.insideOwnBubble(player.uuid(), at(5.5D, 61D, 0.5D))).isTrue();
    assertThat(stasis.insideOwnBubble(player.uuid(), at(5.5D, 61D, 8.5D))).isFalse();
    assertThat(stasis.open(player, at(30.5D, 61D, 0.5D), 3D, now, now + 5000L)).isNotNull();
    assertThat(stasis.open(player, at(40.5D, 61D, 0.5D), 3D, now, now + 5000L)).isNull();
    stasis.shutdown();
  }

  @Test
  void pathCentersStayOneRadiusApart() {
    List<Loc> centers = ChronosStasis.pathCenters(List.of(at(0D, 61D, 0D), at(6D, 61D, 0D)), 2D);

    assertThat(centers).hasSize(4);
    assertThat(centers.get(3).x()).isEqualTo(6D);
    assertThat(ChronosStasis.pathCenters(List.of(), 2D)).isEmpty();
  }

  @Test
  void anEnemyPlayerInAFieldIsSlowedNeverFrozen() {
    FakePlayer enemy = platform.player("Enemy", 2.5D, 61D, 0.5D);
    adapt.join(enemy);
    ChronosStasis stasis = stasis(1);
    long now = System.currentTimeMillis();
    stasis.open(player, at(0.5D, 61D, 0.5D), 5D, now, now + 5000L);

    for (int pulse = 0; pulse < 4; pulse++) {
      stasis.tick();
      platform.scheduler().advance(1);
    }

    EffectInstance slowness = enemy.effect(Id.minecraft("slowness"));
    assertThat(slowness).isNotNull();
    assertThat(slowness.amplifier()).isEqualTo(1);
    stasis.shutdown();
  }

  @Test
  void aDampedShotKeepsPartOfItsSpeedThenDrops() {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(3.5D, 62D, 0.5D)));
    arrow.setVelocity(new Vec3(2D, 0.2D, 0D));

    assertThat(ChronosStasisField.dampProjectile(arrow, 0.5D, 3)).isTrue();
    assertThat(arrow.velocity().x()).isCloseTo(1D, within(1.0E-9D));
    platform.scheduler().advance(3);
    assertThat(arrow.velocity().x()).isZero();

    FakeProjectile held = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), at(5.5D, 62D, 0.5D)));
    TemporalFreezeRegistry.acquire(held);
    assertThat(ChronosStasisField.dampProjectile(held, 0.5D, 3)).isFalse();
  }

  @Test
  void whereTicksDoNotScaleTheBoostIsTimedAttributes() {
    FakeLiving golem = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(2.5D, 61D, 0.5D)));
    golem.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    golem.setAttributeBase(Attributes.ATTACK_DAMAGE, 4D);

    assertThat(ChronosFidelity.hastenOrBoost(golem, 1.5D, 20, "hooks", 0.5D, 0.25D)).isTrue();
    assertThat(golem.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.3D, within(1.0E-9D));
    assertThat(golem.attributeValue(Attributes.ATTACK_DAMAGE)).isCloseTo(5D, within(1.0E-9D));
    platform.scheduler().advance(21);
    assertThat(golem.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.2D, within(1.0E-9D));
    assertThat(ChronosFidelity.hastenOrBoost(golem, 1.5D, 20, "hooks", 0D, 0D)).isFalse();
  }

  @Test
  void aFreezeStopsTheEntitysTicksWhereTheyScaleAndReleaseRestoresThem() {
    FakeLiving mob = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(2.5D, 61D, 0.5D)));
    assertThat(ChronosTime.freeze(mob, 40)).isFalse();

    List<Double> scaled = new CopyOnWriteArrayList<>();
    List<EntityRef> cleared = new CopyOnWriteArrayList<>();
    AdaptPorts.install(TimePort.class, new TimePort() {
      @Override
      public boolean entitiesAvailable() {
        return true;
      }

      @Override
      public boolean scale(EntityRef entity, double factor, int ticks) {
        scaled.add(factor);
        return true;
      }

      @Override
      public void clear(EntityRef entity) {
        cleared.add(entity);
      }
    });
    try {
      assertThat(ChronosTime.freeze(mob, 40)).isTrue();
      assertThat(scaled).containsExactly(0D);
      assertThat(mob.hasEffect(AdaptIds.Effects.SLOWED_TIME)).isTrue();
      ChronosTime.release(mob);
      assertThat(cleared).containsExactly(mob);
    } finally {
      AdaptPorts.uninstall(TimePort.class);
    }
  }

  @Test
  void whereTicksDoNotScaleARootIsHeavySlownessAndAStop() {
    FakeLiving mob = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(2.5D, 61D, 0.5D)));
    mob.setVelocity(new Vec3(0.4D, 0.2D, 0D));

    ChronosRoot.root(mob, 40, 6);

    assertThat(mob.effect(Id.minecraft("slowness")).amplifier()).isEqualTo(6);
    assertThat(mob.velocity()).isEqualTo(Vec3.ZERO);
  }

  @Test
  void whereTicksDoNotScaleStasisSlowsThroughTimedAttributes() {
    FakeLiving mob = platform.world().add(new FakeLiving(Id.minecraft("zombie"), at(2.5D, 61D, 0.5D)));
    mob.setAttributeBase(Attributes.MOVEMENT_SPEED, 0.2D);
    ChronosStasisField field = adaptation(ChronosStasisField.ID, ChronosStasisField.class);

    ChronosStasisField.applyStasis(field, mob, 2, 0, 20);

    assertThat(mob.attributeValue(Attributes.MOVEMENT_SPEED)).isLessThan(0.2D);
    platform.scheduler().advance(21);
    assertThat(mob.attributeValue(Attributes.MOVEMENT_SPEED)).isCloseTo(0.2D, within(1.0E-9D));
  }

  @Test
  void aPrivateRecallHistoryKeepsOneSnapshotPerInterval() {
    ChronosRecallHistory history = new ChronosRecallHistory(new ConcurrentHashMap<>(),
        new ConcurrentHashMap<>());
    assertThat(history.trail(player.uuid())).isNull();

    history.capture(player, 60_000L, 60_000L);
    history.capture(player, 60_000L, 60_000L);

    Deque<ChronosRecallHistory.Snapshot> trail = history.trail(player.uuid());
    assertThat(trail).singleElement().satisfies((ChronosRecallHistory.Snapshot snapshot) ->
        assertThat(snapshot.x()).isEqualTo(0.5D));
  }

  @Test
  void aBottlesStoredTimeReadsBackAsWritten() {
    ItemRef bottle = ChronoTimeBottle.withStoredSeconds(0D);

    ChronoTimeBottle.setStoredSeconds(bottle, 42.5D);

    assertThat(ChronoTimeBottle.getStoredSeconds(bottle)).isEqualTo(42.5D);
  }

  @Test
  void carriedBottlesPayHandsFirstOrNotAtAll() {
    player.inventory().setMainHand(ChronoTimeBottle.withStoredSeconds(10D));
    player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(10D));
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(10D));

    assertThat(ChronoTimeBottle.spendCarried(player, 100D)).isFalse();
    assertThat(ChronosRestoration.storedSeconds(player.inventory())).isCloseTo(30D, within(1.0E-9D));
    assertThat(ChronoTimeBottle.spendCarried(player, 15D)).isTrue();
    assertThat(stored(player.inventory().mainHand())).isZero();
    assertThat(stored(player.inventory().offHand())).isCloseTo(5D, within(1.0E-9D));
    assertThat(stored(player.inventory().item(5))).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void aShortfallPayerCoversOnlyTheGapAndOnlyForFieldAndRecallCosts() {
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(10D));
    List<Double> asked = new CopyOnWriteArrayList<>();
    Subscription payer = ChronosBottle.shortfallPayer(
        (PlayerRef who, ChronosBottle.CostKind kind) -> kind != ChronosBottle.CostKind.BOMB,
        (PlayerRef who, Double missing) -> {
          asked.add(missing);
          return missing > 25D ? 0 : (int) Math.ceil(missing);
        });
    try {
      assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.ACCELERATE, 30D)).isFalse();
      assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.BOMB, 30D)).isFalse();
      assertThat(asked).isEmpty();

      assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.RECALL, 40D)).isFalse();
      assertThat(stored(player.inventory().item(5))).isCloseTo(10D, within(1.0E-9D));

      assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.RECALL, 4D)).isTrue();
      assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.STASIS, 30D)).isTrue();
      assertThat(asked).containsExactly(30D, 24D);
      assertThat(stored(player.inventory().item(5))).isZero();
    } finally {
      payer.cancel();
    }
    assertThat(ChronosBottle.pay(player, ChronosBottle.CostKind.RECALL, 1D)).isFalse();
  }

  @Test
  void aCoveredFieldTakesTheChosenExtensionAndAnUncoveredOneWhatTheBottlesAfford() {
    ChronosTimeInABottle bottle = learn(ChronosTimeInABottle.ID, ChronosTimeInABottle.class);
    ChronosStasisField field = adaptation(ChronosStasisField.ID, ChronosStasisField.class);
    assertThat(PlayerPreferences.set(bottle, profile, ChronosTimeInABottle.EXTENSION,
        ChronosTimeInABottle.Extension.FOUR)).isTrue();
    player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(90D));

    assertThat(ChronosBottle.extension(field, player, ChronosBottle.CostKind.STASIS))
        .isEqualTo(ChronosTimeInABottle.Extension.THREE);
    Subscription payer = ChronosBottle.shortfallPayer(
        (PlayerRef who, ChronosBottle.CostKind kind) -> kind == ChronosBottle.CostKind.STASIS,
        (PlayerRef who, Double missing) -> (int) Math.ceil(missing));
    try {
      assertThat(ChronosBottle.extension(field, player, ChronosBottle.CostKind.STASIS))
          .isEqualTo(ChronosTimeInABottle.Extension.FOUR);
      assertThat(ChronosBottle.extension(field, player, ChronosBottle.CostKind.BOMB))
          .isEqualTo(ChronosTimeInABottle.Extension.THREE);
      assertThat(ChronosBottle.payExtension(player, ChronosBottle.CostKind.STASIS,
          ChronosTimeInABottle.Extension.FOUR)).isTrue();
      assertThat(ChronosRestoration.storedSeconds(player.inventory())).isZero();
    } finally {
      payer.cancel();
    }
    assertThat(ChronosBottle.payExtension(player, ChronosBottle.CostKind.STASIS,
        ChronosTimeInABottle.Extension.OFF)).isTrue();
  }

  @Test
  void aShadeStandsWhereDecoysDrawAndIsNothingElsewhere() {
    assertThat(ChronosTemporalEcho.shade(player, at(3.5D, 61D, 0.5D), 20)).isNull();

    EntityRef body = mock(EntityRef.class);
    Decoy decoy = mock(Decoy.class);
    when(decoy.entity()).thenReturn(body);
    List<DecoySpec> specs = new CopyOnWriteArrayList<>();
    AdaptPorts.install(DecoyPort.class, new DecoyPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Decoy> spawn(PlayerRef owner, Loc at, DecoySpec spec) {
        specs.add(spec);
        return Optional.of(decoy);
      }
    });

    assertThat(ChronosTemporalEcho.shade(player, at(3.5D, 61D, 0.5D), 20)).isSameAs(body);
    assertThat(specs).singleElement().satisfies((DecoySpec spec) -> assertThat(spec.lifetimeTicks()).isEqualTo(20));
  }

  @Test
  void accelerateSpeedsBlocksInsideItsAuraOnly() {
    ChronosAccelerate accelerate = adaptation(ChronosAccelerate.ID, ChronosAccelerate.class);
    assertThat(accelerate.speedAt(player, platform.world().blockAt(2, 61, 0))).isEqualTo(1D);

    learn(ChronosAccelerate.ID, ChronosAccelerate.class);

    assertThat(accelerate.speedAt(player, platform.world().blockAt(2, 61, 0))).isEqualTo(2D);
    assertThat(accelerate.speedAt(player, platform.world().blockAt(20, 61, 0))).isEqualTo(1D);
  }

  @Test
  void recallCooldownScalesMultiplyAndEndWithTheirSubscription() {
    ChronosInstantRecall recall = adaptation(ChronosInstantRecall.ID, ChronosInstantRecall.class);
    long base = recall.scaledCooldownMillis(player, 1);

    Subscription half = ChronosInstantRecall.cooldownScale((PlayerRef who) -> 0.5D);
    try {
      assertThat(recall.scaledCooldownMillis(player, 1)).isEqualTo(Math.round(base * 0.5D));
    } finally {
      half.cancel();
    }
    assertThat(recall.scaledCooldownMillis(player, 1)).isEqualTo(base);
  }

  @Test
  void theSharedRescueCooldownNeverShortens() {
    assertThat(ChronosRewind.onSharedCooldown(player)).isFalse();

    ChronosRewind.startSharedCooldown(player, 60_000L);
    ChronosRewind.startSharedCooldown(player, 1L);

    assertThat(ChronosRewind.onSharedCooldown(player)).isTrue();
  }

  @Test
  void aDetonatingBombTellsItsListeners() throws Exception {
    ChronosTimeBomb bomb = learn(ChronosTimeBomb.ID, ChronosTimeBomb.class);
    List<Loc> centers = new CopyOnWriteArrayList<>();
    ChronosTimeBomb.onDetonate(Id.adapt("test/hooks"), (PlayerRef owner, Loc center) -> {
      if (owner.uuid().equals(player.uuid())) {
        centers.add(center);
      }
    });
    Method deploy = ChronosTimeBomb.class.getDeclaredMethod("deployField", UUID.class, int.class, Loc.class);
    deploy.setAccessible(true);

    deploy.invoke(bomb, player.uuid(), 1, at(4.5D, 61D, 0.5D));

    assertThat(centers).singleElement().satisfies((Loc center) -> assertThat(center.x()).isEqualTo(4.5D));
  }

  @Test
  void anOwnersBubbleExtendsOnlyAtItsOwnCenter() {
    ChronosStasis stasis = stasis(-1);
    long now = System.currentTimeMillis();
    ChronosStasis.StasisBubble bubble = stasis.open(player, at(0.5D, 61D, 0.5D), 3D, now, now + 1000L);
    assertThat(bubble).isNotNull();

    assertThat(stasis.extend(UUID.randomUUID(), at(0.5D, 61D, 0.5D), 20)).isFalse();
    assertThat(stasis.extend(player.uuid(), at(4.5D, 61D, 0.5D), 20)).isFalse();
    assertThat(stasis.extend(player.uuid(), at(0.5D, 61D, 0.5D), 20)).isTrue();
    stasis.shutdown();
  }

  @Test
  void aFidelityBoxDrawsOnlyForViewersWhoseClientRendersMarks() {
    Loc minimum = at(0D, 61D, 0D);
    assertThat(ChronosFidelity.box(player, "hooks", minimum, new Vec3(1D, 1D, 1D), new Rgb(255, 255, 255), 20)).isFalse();

    List<String> keys = new CopyOnWriteArrayList<>();
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean box(String channel, String key, PlayerRef viewer, Loc min, Vec3 size, MarkStyle style,
                         int durationTicks) {
        keys.add(key);
        return true;
      }
    });
    try {
      assertThat(ChronosFidelity.box(player, "hooks", minimum, new Vec3(1D, 1D, 1D), new Rgb(255, 255, 255), 20)).isTrue();
      assertThat(keys).containsExactly("hooks");
    } finally {
      AdaptPorts.uninstall(MarkPort.class);
    }
  }

  @Test
  void aDeferredShareLeavesTheHitAndBecomesDebtWhenTheHitLands() {
    ChronosBorrowedTime borrowed = adaptation(ChronosBorrowedTime.ID, ChronosBorrowedTime.class);
    EntityDamageEvent small = new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 0.5D,
        FinalDamage.IDENTITY);
    borrowed.debt.defer(player, small, 0.5D, 1D, 4);
    assertThat(small.damage()).isEqualTo(0.5D);

    EntityDamageEvent hit = fall();
    borrowed.debt.defer(player, hit, 0.5D, 1D, 4);
    assertThat(hit.damage()).isCloseTo(2D, within(1.0E-9D));
    assertThat(borrowed.debt.owed(player.uuid())).isZero();

    borrowed.debt.finish(hit);
    assertThat(borrowed.debt.owed(player.uuid())).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void advancingACropGrowsItOneStageAndARipeOneNotAtAll() {
    ChronosAccelerate accelerate = adaptation(ChronosAccelerate.ID, ChronosAccelerate.class);
    platform.world().set(new BlockPos(2, 61, 0), FakeBlockState.of("wheat").with("age", "3"));
    platform.world().set(new BlockPos(3, 61, 0), FakeBlockState.of("wheat").with("age", "7"));

    assertThat(ChronosAura.advanceCrop(accelerate, player, platform.world().blockAt(2, 61, 0))).isTrue();
    assertThat(platform.world().blockAt(2, 61, 0).state().age()).isEqualTo(4);
    assertThat(ChronosAura.advanceCrop(accelerate, player, platform.world().blockAt(3, 61, 0))).isFalse();
    assertThat(ChronosAura.advanceCrop(accelerate, player, platform.world().blockAt(4, 61, 0))).isFalse();
  }

  @Test
  void aReappliedEffectLandsUnderTheGuardAndTheGuardLiftsAfter() {
    ChronosAccelerate owner = adaptation(ChronosAccelerate.ID, ChronosAccelerate.class);
    List<UUID> guarded = new CopyOnWriteArrayList<>();
    ConcurrentHashMap<UUID, Boolean> reapplying = new ConcurrentHashMap<>() {
      @Override
      public Boolean put(UUID key, Boolean value) {
        guarded.add(key);
        return super.put(key, value);
      }
    };
    ChronosEffectStretch stretch = new ChronosEffectStretch(owner, reapplying, (PlayerRef who, int ticks) -> {
    });

    stretch.reapply(player, EffectInstance.of(Id.minecraft("speed"), 100, 1));

    assertThat(guarded).containsExactly(player.uuid());
    assertThat(stretch.isReapplying(player.uuid())).isFalse();
    assertThat(player.effect(Id.minecraft("speed")).durationTicks()).isEqualTo(100);
  }

  @Test
  void aSwapChronosUsedIsTakenOnceAndAnotherSwapNever() {
    PlayerSwapHandItemsEvent used = new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(),
        player.inventory().offHand());
    PlayerSwapHandItemsEvent other = new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(),
        player.inventory().offHand());
    ChronosGesture.use(used);

    assertThat(used.isCancelled()).isTrue();
    assertThat(ChronosGesture.take(other)).isFalse();
    assertThat(ChronosGesture.take(used)).isTrue();
    assertThat(ChronosGesture.take(used)).isFalse();
  }

  private EntityDamageEvent fall() {
    return new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 4D, FinalDamage.IDENTITY);
  }

  private ChronosStasis stasis(int playerSlowAmplifier) {
    ChronosStasisField owner = adaptation(ChronosStasisField.ID, ChronosStasisField.class);
    return new ChronosStasis(owner, StoppedTime.STASIS, () -> new ChronosStasis.Tuning(false, 2, 0, 20, 250L, 4,
        400L, 0D, 0D, 0, playerSlowAmplifier));
  }

  private static double stored(ItemRef item) {
    return ChronoTimeBottle.getStoredSeconds(item);
  }

  private Loc at(double x, double y, double z) {
    return new Loc(platform.world(), x, y, z);
  }

  private <A extends Adaptation<?>> A adaptation(Id id, Class<A> type) {
    return type.cast(adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(id));
  }

  private <A extends Adaptation<?>> A learn(Id id, Class<A> type) {
    A adaptation = adaptation(id, type);
    profile.getData().getSkillLine("chronos").setAdaptation(adaptation, 1);
    return adaptation;
  }
}
