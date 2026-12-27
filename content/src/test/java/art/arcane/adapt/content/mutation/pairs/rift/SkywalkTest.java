package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.rift.RiftTeleports;
import art.arcane.adapt.content.adaptation.rift.upgraded.PhaseStep;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerTeleportEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Agility, third ability: Skywalk chains Phase Step blinks in mid-air and refills Skyrunner's charges. */
class SkywalkTest {
  private static final long GAP = 400L;

  @TempDir
  Path data;

  private SignatureBench bench;
  private PhaseStep phase;
  private Skyrunner skyrunner;
  private int hops;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelChainsTwoMoreBlinksThenTheNormalRechargeReturns() {
    learn(1);

    assertThat(blinksUntilNormalRecharge()).isEqualTo(3);
  }

  @Test
  void theChainGrowsWithTheLevel() {
    learn(2);
    assertThat(blinksUntilNormalRecharge()).as("level 2").isEqualTo(4);
    land();
    bench.kit.learn("rift", "agility", AbilitySlot.THIRD, 3);
    airborne();
    assertThat(blinksUntilNormalRecharge()).as("level 3").isEqualTo(5);
  }

  @Test
  void aChainedBlinkIsReadyAfterTheGapAlone() {
    learn(1);
    airborne();

    assertThat(recharge()).isEqualTo(GAP);
    blink();
    assertThat(recharge()).isEqualTo(GAP);
  }

  @Test
  void landingEndsTheChainAndTheNextAirtimeStartsAFreshOne() {
    learn(1);
    land();
    long normal = recharge();
    airborne();
    assertThat(blinksUntilNormalRecharge()).isEqualTo(3);
    assertThat(recharge()).isEqualTo(normal);

    land();
    assertThat(recharge()).as("on the ground").isEqualTo(normal);
    airborne();
    assertThat(blinksUntilNormalRecharge()).isEqualTo(3);
  }

  @Test
  void waterAMountOrAGlideEndTheChainToo() {
    learn(1);
    for (Runnable end : List.<Runnable>of(
        () -> bench.player.setInWater(true),
        () -> new FakeLiving(Id.minecraft("horse"), bench.player.location()).addPassenger(bench.player),
        () -> bench.player.setGliding(true))) {
      airborne();
      assertThat(blinksUntilNormalRecharge()).isEqualTo(3);
      end.run();
      move();
      bench.player.setInWater(false);
      bench.player.setGliding(false);
      if (bench.player.vehicle() != null) {
        bench.player.vehicle().eject();
      }
      airborne();
      assertThat(recharge()).as("a fresh chain").isEqualTo(GAP);
    }
  }

  @Test
  void everyAirBlinkRefillsSkyrunnersCharges() {
    learn(1);
    airborne();
    int full = skyrunner.getMidAirCharges(1);
    skyrunner.setCharges(bench.player, 0, full);

    blink();

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(full);
  }

  @Test
  void anAirBlinkKeepsChargesAboveTheMaximum() {
    learn(1);
    airborne();
    int full = skyrunner.getMidAirCharges(1);
    skyrunner.setCharges(bench.player, full + 2, full);

    blink();

    assertThat(skyrunner.charges.get(bench.player.uuid())).isEqualTo(full + 2);
  }

  @Test
  void aBlinkFromTheGroundChainsNothingAndRefillsNothing() {
    learn(1);
    land();
    int full = skyrunner.getMidAirCharges(1);
    skyrunner.setCharges(bench.player, 0, full);

    blink();

    assertThat(skyrunner.charges.getOrDefault(bench.player.uuid(), 0)).isZero();
    assertThat(recharge()).isGreaterThan(GAP);
  }

  @Test
  void aPlayerWhoHasNotLearnedItKeepsTheNormalRecharge() {
    bench.kit.mutate("rift", "agility");
    phase = bench.upgrade("rift", PhaseStep.class, 1);
    airborne();

    assertThat(recharge()).isGreaterThan(GAP);
  }

  private void learn(int level) {
    bench.ability("rift", "agility", AbilitySlot.THIRD, level);
    assertThat(bench.handler("rift", "agility", AbilitySlot.THIRD, Skywalk.class)).isNotNull();
    phase = bench.upgrade("rift", PhaseStep.class, 1);
    skyrunner = bench.upgrade("agility", Skyrunner.class, 1);
    airborne();
  }

  /** Blinks in the air until Phase Step's recharge is no longer the short gap; the number of blinks that took. */
  private int blinksUntilNormalRecharge() {
    int count = 0;
    while (recharge() == GAP && count < 10) {
      blink();
      count++;
    }
    return count;
  }

  private void blink() {
    hops++;
    Loc to = new Loc(bench.world, 0.5D, SignatureBench.Y + 2D, 0.5D + 6D * hops);
    RiftTeleports.phasing(bench.player, to);
    PlayerTeleportEvent e = bench.adapt.post(new PlayerTeleportEvent(bench.player, bench.player.location(), to,
        TeleportCause.PLUGIN));
    bench.player.moveTo(e.to());
    bench.advance(2);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void airborne() {
    bench.player.setOnGround(false);
    move();
  }

  private void land() {
    bench.player.setOnGround(true);
    move();
  }

  /** What Phase Step would charge as its recharge for the player right now. */
  private long recharge() {
    try {
      Method method = PhaseStep.class.getDeclaredMethod("cooldownMillis", PlayerRef.class);
      method.setAccessible(true);
      return (long) method.invoke(phase, bench.player);
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
  }
}
