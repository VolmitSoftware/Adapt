package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Discovery, second ability: Retrace rewinds the player along their own recorded footsteps. */
class RetraceTest {
  private static final double STORED = 60D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    for (int x = -10; x <= 40; x++) {
      bench.world.set(x, SignatureBench.Y - 1, 0, "stone");
    }
    bench.player.holding(FakeItem.of("clock"));
    bench.player.inventory().setOffHand(ChronoTimeBottle.withStoredSeconds(STORED));
    bench.player.setOnGround(true);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void retraceMovesByTeleportAlongRecordedPoints() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 20.5D);

    retrace();
    bench.advance(10);

    double x = bench.player.location().x();
    assertThat(x).isLessThan(15D);
    assertThat(x - Math.floor(x)).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(bench.player.keptRotationTeleports()).isPositive();
    assertThat(stored()).isCloseTo(STORED - 1D, within(1.0E-6D));
  }

  @Test
  void aHigherLevelRetracesFaster() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 3);
    walk(0.5D, 30.5D);

    retrace();
    bench.advance(4);

    assertThat(bench.player.location().x()).isCloseTo(30.5D - 5D, within(1.0E-6D));
  }

  @Test
  void theRetraceStopsAtTheEndOfThePath() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 10.5D);

    retrace();
    bench.advance(40);

    assertThat(bench.player.location().x()).isCloseTo(0.5D, within(1.0E-6D));
    assertThat(bench.player.fallDistance()).isZero();
  }

  @Test
  void sneakingStops() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 20.5D);
    retrace();
    bench.advance(4);

    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    double stopped = bench.player.location().x();
    bench.advance(20);

    assertThat(stopped).isLessThan(20.5D);
    assertThat(bench.player.location().x()).isEqualTo(stopped);
  }

  @Test
  void damageStops() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 20.5D);
    retrace();
    bench.advance(4);

    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 2D,
        FinalDamage.IDENTITY));
    double stopped = bench.player.location().x();
    bench.advance(20);

    assertThat(bench.player.location().x()).isEqualTo(stopped);
  }

  @Test
  void glidingAndRidingAreNotRecorded() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 10.5D);
    bench.player.setGliding(true);
    walk(11.5D, 20.5D);
    bench.player.setGliding(false);

    retrace();
    bench.advance(20);

    assertThat(bench.player.location().x()).isCloseTo(20.5D, within(1.0E-6D));
    assertThat(bench.player.keptRotationTeleports()).isZero();
    assertThat(stored()).isCloseTo(STORED, within(1.0E-6D));
  }

  @Test
  void aLargeGapEndsTheRetrace() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 5.5D);
    walk(12.5D, 20.5D);

    retrace();
    bench.advance(40);

    assertThat(bench.player.location().x()).isCloseTo(12.5D, within(1.0E-6D));
  }

  @Test
  void cooldownStartsWhenTheRetraceEnds() {
    Retrace retrace = (Retrace) bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1).getSignature();
    walk(0.5D, 30.5D);

    retrace();
    bench.advance(4);
    assertThat(bench.ready(retrace)).as("ready while retracing").isTrue();
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
    assertThat(bench.ready(retrace)).as("cooling down after the end").isFalse();
    double stopped = bench.player.location().x();
    clock.advance(1_000L);

    retrace();
    bench.advance(20);

    assertThat(bench.player.location().x()).isEqualTo(stopped);
  }

  @Test
  void claimStubStopsAtTheEdge() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    walk(0.5D, 20.5D);
    Protector deny = new DenyWestOf(10D);
    AdaptApi.protection().register(deny);
    try {
      retrace();
      bench.advance(40);

      assertThat(bench.player.location().x()).isCloseTo(10.5D, within(1.0E-6D));
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void withoutStoredTimeNothingHappens() {
    bench.ability("chronos", "discovery", AbilitySlot.SECOND, 1);
    bench.player.inventory().setOffHand(FakeItem.empty());
    walk(0.5D, 20.5D);

    retrace();
    bench.advance(20);

    assertThat(bench.player.location().x()).isCloseTo(20.5D, within(1.0E-6D));
  }

  private double stored() {
    return ChronoTimeBottle.getStoredSeconds(bench.player.inventory().offHand());
  }

  /** Walks the floor one block at a time from {@code fromX} to {@code toX}, a second apart. */
  private void walk(double fromX, double toX) {
    for (double x = fromX; x <= toX + 1.0E-6D; x += 1D) {
      Loc from = bench.player.location();
      Loc to = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
      bench.player.moveTo(to);
      clock.advance(1_000L);
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    }
  }

  private void retrace() {
    bench.player.setSneaking(true);
    AuraBench.use(bench, null);
    bench.player.setSneaking(false);
  }

  /** Refuses the region check west of a line. */
  private record DenyWestOf(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return check != ProtectionCheck.REGION || location == null || location.x() >= x;
    }
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }
}
