package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Kinetics, second ability: Breach Leap throws you out of the water. */
class BreachLeapTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillKinetics.class, "kinetics");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void leavingTheWaterAtASprintThrowsYouUp() {
    sea.ability(AbilitySlot.SECOND, 1, BreachLeap.class);

    breach();

    assertThat(sea.bench.player.velocity().y()).isGreaterThan(0.5D);
  }

  @Test
  void withoutTheAbilityYouRiseAsUsual() {
    sea.mutateOnly();

    breach();

    assertThat(sea.bench.player.velocity().y()).isEqualTo(0.3D);
  }

  @Test
  void aSwimmerRisingOutOfTheWaterIsThrownThoughTheServerHoldsNoVelocityAndThisTickBroughtNoMove() {
    sea.ability(AbilitySlot.SECOND, 1, BreachLeap.class);
    sea.inWater(true);
    sea.bench.player.setSprinting(true);
    move();
    sea.bench.player.setInWater(false);
    sea.bench.player.setSwimming(false);
    sea.bench.player.setVelocity(Vec3.ZERO);
    sea.bench.player.setMovement(Vec3.ZERO);

    rise();

    assertThat(sea.bench.player.velocity().y()).isGreaterThan(0.5D);
  }

  private void breach() {
    sea.inWater(true);
    sea.bench.player.setSprinting(true);
    move();
    sea.bench.player.setInWater(false);
    sea.bench.player.setSwimming(false);
    sea.bench.player.setVelocity(new Vec3(0D, 0.3D, 0D));
    rise();
  }

  /** The move that carries the swimmer up out of the water. */
  private void rise() {
    Loc at = sea.bench.player.location();
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, at, at.add(0D, 0.3D, 0D)));
  }

  private void move() {
    sea.bench.adapt.post(new PlayerMoveEvent(sea.bench.player, sea.bench.player.location(), sea.bench.player.location()));
  }
}
