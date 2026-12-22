package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.fx.RewindShade;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ChronosShadeTest {
  @TempDir Path data;
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer attacker;
  private FakeLiving target;

  @Test
  void echoStrikeCrossesTheVictimWhileTemporalEchoCutsDown() {
    var back = RewindShadows.Cut.BACKHAND;
    var over = RewindShadows.Cut.OVERHAND;
    var start = RewindShadows.swingPose(0, 0, 0, 6, 6, back).translation();
    var finish = RewindShadows.swingPose(0, 0, 6, 6, 6, back).translation();
    assertThat(start.x()).isPositive();
    assertThat(finish.x()).isNegative();
    assertThat(Math.abs(finish.y() - start.y())).isLessThan(0.25);
    var raised = RewindShadows.swingPose(0, 0, 0, 5, 6, over).translation();
    var lowered = RewindShadows.swingPose(0, 0, 5, 5, 6, over).translation();
    assertThat(raised.y() - lowered.y()).isGreaterThan(0.8);
  }

  @Test
  void theEchoShadeStandsClearOfItsOwnersCameraAndOutlivesTheCut() {
    for (int tick : new int[] {0, 5}) {
      var head = RewindShadows.swingPose(0, 0, tick, 5, 0, RewindShadows.Cut.OVERHAND).translation();
      assertThat(Math.hypot(head.x(), head.z())).isGreaterThan(0.9);
    }
    assertThat(RewindShadows.SWING_LINGER).isGreaterThanOrEqualTo(20);
  }

  @Test
  void theEchoShadeThinsAwayAtTheEndOfItsLingerInsteadOfVanishing() {
    int impact = 5;
    int end = impact + RewindShadows.SWING_LINGER;
    for (int part = 0; part < 7; part++) {
      double held = RewindShadows.swingPose(0, 0, end - RewindShadows.THIN, impact, part, RewindShadows.Cut.OVERHAND)
          .scale().x();
      double middle = RewindShadows.swingPose(0, 0, end - RewindShadows.THIN / 2, impact, part, RewindShadows.Cut.OVERHAND)
          .scale().x();
      double last = RewindShadows.swingPose(0, 0, end, impact, part, RewindShadows.Cut.OVERHAND).scale().x();
      assertThat(held).isEqualTo(RewindShadows.swingPose(0, 0, impact, impact, part, RewindShadows.Cut.OVERHAND)
          .scale().x());
      assertThat(middle).isLessThan(held).isGreaterThan(last);
      assertThat(last).isLessThan(held * 0.1);
    }
    Transform body = RewindShadows.swingPose(0, 0, end, impact, 1, RewindShadows.Cut.OVERHAND);
    Transform full = RewindShadows.swingPose(0, 0, impact, impact, 1, RewindShadows.Cut.OVERHAND);
    assertThat(body.scale().y()).isEqualTo(full.scale().y());
  }

  @Test
  void aRewindShadeHoldsFullStrengthForOverASecondBeforeItThins() {
    assertThat(RewindShade.strength(0)).isEqualTo(1);
    assertThat(RewindShade.strength(24)).isEqualTo(1);
    assertThat(RewindShade.strength(RewindShade.LIFE - 1)).isBetween(0.0, 0.2);
    assertThat(RewindShade.strength(RewindShade.LIFE)).isZero();
    assertThat(RewindShade.DURATION).isBetween(40, 70);
  }

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    attacker = platform.player("Shade", 0.5, 61, 0.5);
    attacker.holding(FakeItem.tool("iron_shovel", 250));
    attacker.setLineOfSight(true);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    var echo = adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(ChronosTemporalEcho.ID);
    adapt.join(attacker).getData().getSkillLine("chronos").setAdaptation(echo, 1);
    target = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5, 61, 0.5)));
    target.setHealth(20);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private EntityDamageByEntityEvent hit() {
    return new EntityDamageByEntityEvent(target, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 10D, false, null);
  }

  @Test
  void theShovelSwingsOnceAfterTheOriginalAndPreservesHurtImmunity() {
    target.setNoDamageTicks(12);
    adapt.post(hit());
    adapt.post(hit());
    platform.scheduler().advance(4);
    assertThat(target.health()).isEqualTo(20);
    platform.scheduler().advance(1);
    assertThat(target.health()).isEqualTo(15.5);
    assertThat(target.noDamageTicks()).isEqualTo(12);
  }

  @Test
  void aCancelledAttackAndALostSightLineDoNoDamage() {
    var refused = hit();
    refused.setCancelled(true);
    adapt.post(refused);
    platform.scheduler().advance(5);
    assertThat(target.health()).isEqualTo(20);
    adapt.post(hit());
    attacker.setLineOfSight(false);
    platform.scheduler().advance(5);
    assertThat(target.health()).isEqualTo(20);
  }

  @Test
  void offhandClockReturnsTheTargetWithoutRepeatingDamage() {
    attacker.setSneaking(true);
    attacker.inventory().setOffHand(FakeItem.of("clock"));
    adapt.post(hit());
    target.moveTo(new Loc(platform.world(), 6.5, 61, 0.5));
    platform.scheduler().advance(39);
    assertThat(target.location().x()).isEqualTo(6.5);
    platform.scheduler().advance(2);
    assertThat(target.location().x()).isEqualTo(2.5);
    assertThat(target.health()).isEqualTo(20);
  }
}
