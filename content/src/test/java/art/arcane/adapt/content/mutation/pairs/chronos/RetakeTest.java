package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Agility, second ability: Retake returns a mid-air swap to the block the airtime began on. */
class RetakeTest {
  private static final double EDGE_X = 0.5D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    floorAt(EDGE_X);
    floorAt(3.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void swapInAirReturnsToTheTakeoffBlock() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    jumpFrom(EDGE_X);
    flyTo(3.5D);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(bench.player.location().x()).isCloseTo(EDGE_X, within(1.0E-6D));
    assertThat(bench.player.fallDistance()).isZero();
    assertThat(swap.isCancelled()).isTrue();
  }

  @Test
  void refillsSkyrunnerChargesOnArrival() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 2);
    int full = skyrunner.getMidAirCharges(2);
    jumpFrom(EDGE_X);
    skyrunner.setCharges(bench.player, 0, full);
    flyTo(3.5D);

    swap(false);

    assertThat(skyrunner.charges.getOrDefault(bench.player.uuid(), 0)).isEqualTo(full);
  }

  @Test
  void keepsSkyrunnerChargesAboveTheMaximum() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    Skyrunner skyrunner = bench.upgrade("agility", Skyrunner.class, 2);
    int full = skyrunner.getMidAirCharges(2);
    jumpFrom(EDGE_X);
    skyrunner.setCharges(bench.player, full + 2, full);
    flyTo(3.5D);

    swap(false);

    assertThat(bench.player.location().x()).isCloseTo(EDGE_X, within(1.0E-6D));
    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(full + 2);
  }

  @Test
  void keepsTheSlipstreamBonus() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    Slipstream stream = bench.upgrade("agility", Slipstream.class, 1);
    bench.player.setSprinting(true);
    long now = 1_000L;
    for (int update = 0; update < 600; update++) {
      stream.runRamp.update(bench.player, stream.ramp(stream.getActiveLevel(bench.player)), now += 1_000L);
    }
    double built = stream.bonus(bench.player);
    jumpFrom(EDGE_X);
    flyTo(3.5D);

    swap(false);

    assertThat(built).isPositive();
    assertThat(bench.player.location().x()).isCloseTo(EDGE_X, within(1.0E-6D));
    assertThat(stream.bonus(bench.player)).isEqualTo(built);
  }

  @Test
  void sneakSwapStillRewindsWithSecondChance() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    jumpFrom(EDGE_X);
    flyTo(3.5D);

    PlayerSwapHandItemsEvent swap = swap(true);

    assertThat(bench.player.location().x()).isCloseTo(3.5D, within(1.0E-6D));
    assertThat(swap.isCancelled()).isFalse();
  }

  @Test
  void outsideTheWindowNothingHappens() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    jumpFrom(EDGE_X);
    flyTo(3.5D);
    clock.advance(4_001L);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(bench.player.location().x()).isCloseTo(3.5D, within(1.0E-6D));
    assertThat(swap.isCancelled()).isFalse();
  }

  @Test
  void aHigherLevelHasALongerWindow() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 3);
    jumpFrom(EDGE_X);
    flyTo(3.5D);
    clock.advance(5_500L);

    swap(false);

    assertThat(bench.player.location().x()).isCloseTo(EDGE_X, within(1.0E-6D));
  }

  @Test
  void aProtectedTakeoffRefuses() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    floorAt(5.5D);
    jumpFrom(5.5D);
    flyTo(7.5D);
    Protector deny = new DenyEastOf(2D);
    AdaptApi.protection().register(deny);
    try {
      PlayerSwapHandItemsEvent swap = swap(false);

      assertThat(bench.player.location().x()).isCloseTo(7.5D, within(1.0E-6D));
      assertThat(swap.isCancelled()).isFalse();
    } finally {
      AdaptApi.protection().unregister(deny);
    }
  }

  @Test
  void theCooldownBlocksASecondUse() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    jumpFrom(EDGE_X);
    flyTo(3.5D);
    swap(false);
    land(3.5D);
    jumpFrom(3.5D);
    flyTo(1.5D);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(bench.player.location().x()).isCloseTo(1.5D, within(1.0E-6D));
    assertThat(swap.isCancelled()).isFalse();
  }

  @Test
  void aGroundSwapIsAPlainHandSwap() {
    bench.ability("chronos", "agility", AbilitySlot.SECOND, 1);
    land(3.5D);

    PlayerSwapHandItemsEvent swap = swap(false);

    assertThat(bench.player.location().x()).isCloseTo(3.5D, within(1.0E-6D));
    assertThat(swap.isCancelled()).isFalse();
  }

  private void floorAt(double x) {
    bench.world.set((int) Math.floor(x), SignatureBench.Y - 1, 0, "stone");
  }

  private void land(double x) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, x, SignatureBench.Y, 0.5D);
    bench.player.moveTo(to);
    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  /** Stands on the block at {@code x} for one move, then leaves the ground there. */
  private void jumpFrom(double x) {
    land(x);
    bench.player.setOnGround(false);
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void flyTo(double x) {
    Loc from = bench.player.location();
    Loc to = new Loc(bench.world, x, SignatureBench.Y + 1D, 0.5D);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private PlayerSwapHandItemsEvent swap(boolean sneaking) {
    bench.player.setSneaking(sneaking);
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.player.setSneaking(false);
    return swap;
  }

  /** Refuses the region check east of a line. */
  private record DenyEastOf(double x) implements Protector {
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
      return check != ProtectionCheck.REGION || location == null || location.x() <= x;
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
