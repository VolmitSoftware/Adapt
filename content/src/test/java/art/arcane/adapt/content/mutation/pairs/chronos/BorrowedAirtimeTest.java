package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Chronos leading Agility, first ability: Borrowed Airtime winds spent mid-air charges back a second later. */
class BorrowedAirtimeTest {
  private static final int DELAY = 20;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Skyrunner skyrunner;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSpentDashReturnsASecondLaterWhileAirborne() {
    learn(1, 2);
    takeOff();

    leftClickAir();
    assertThat(charges()).isEqualTo(1);
    bench.advance(DELAY - 1);
    assertThat(charges()).isEqualTo(1);
    bench.advance(1);

    assertThat(charges()).isEqualTo(2);
  }

  @Test
  void returnsStopAtTheLevelCap() {
    learn(2, 2);
    takeOff();

    leftClickAir();
    leftClickAir();
    bench.advance(DELAY);
    assertThat(charges()).isEqualTo(2);
    leftClickAir();
    bench.advance(DELAY);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void aReturnedChargeSpentAgainCountsTowardTheCap() {
    learn(1, 2);
    takeOff();

    leftClickAir();
    bench.advance(DELAY);
    assertThat(charges()).isEqualTo(2);
    leftClickAir();
    bench.advance(DELAY);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void landingClearsTheCount() {
    learn(1, 2);
    takeOff();
    leftClickAir();
    bench.advance(DELAY);
    land();
    takeOff();

    leftClickAir();
    bench.advance(DELAY);

    assertThat(charges()).isEqualTo(2);
  }

  @Test
  void aChargeSpentOnTheGroundIsNotReturned() {
    learn(1, 2);
    takeOff();
    leftClickAir();
    land();
    takeOff();

    leftClickAir();
    leftClickAir();
    bench.advance(DELAY);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void glidingAndCreativeFlightGetNothing() {
    learn(3, 2);
    takeOff();
    leftClickAir();
    bench.player.setGliding(true);
    bench.advance(DELAY);
    assertThat(charges()).isEqualTo(1);
    bench.player.setGliding(false);
    leftClickAir();
    bench.player.setGameMode(GameMode.CREATIVE);
    bench.player.setFlying(true);

    bench.advance(DELAY);

    assertThat(charges()).isZero();
  }

  @Test
  void worksWithoutPocketWatch() {
    learn(1, 1);
    assertThat(bench.player.isSneaking()).isFalse();
    takeOff();

    leftClickAir();
    assertThat(charges()).isZero();
    bench.advance(DELAY);

    assertThat(charges()).isEqualTo(1);
  }

  @Test
  void aSkyrunnerDashGoesFartherAtHigherLevels() {
    bench.kit.mutate("chronos", "agility");
    skyrunner = bench.upgrade("agility", Skyrunner.class, 2);
    takeOff();
    leftClickAir();
    double plain = bench.player.velocity().z();
    land();
    bench.kit.learn("chronos", "agility", AbilitySlot.FIRST, 1);
    takeOff();
    leftClickAir();
    double first = bench.player.velocity().z();
    land();
    bench.kit.learn("chronos", "agility", AbilitySlot.FIRST, 3);
    takeOff();

    leftClickAir();

    assertThat(plain).isPositive();
    assertThat(first).isCloseTo(plain * 1.25D, within(1.0E-6D));
    assertThat(bench.player.velocity().z()).isCloseTo(plain * 1.6D, within(1.0E-6D));
  }

  private void learn(int level, int skyLevel) {
    bench.ability("chronos", "agility", AbilitySlot.FIRST, level);
    skyrunner = bench.upgrade("agility", Skyrunner.class, skyLevel);
  }

  private int charges() {
    return skyrunner.charges.getOrDefault(bench.player.uuid(), 0);
  }

  private void takeOff() {
    bench.player.setOnGround(true);
    move();
    bench.player.setOnGround(false);
    move();
  }

  private void land() {
    bench.player.setVelocity(Vec3.ZERO);
    bench.player.setOnGround(true);
    move();
  }

  private void move() {
    Loc at = bench.player.location();
    bench.adapt.post(new PlayerMoveEvent(bench.player, at, at));
  }

  private void leftClickAir() {
    bench.player.setVelocity(Vec3.ZERO);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
