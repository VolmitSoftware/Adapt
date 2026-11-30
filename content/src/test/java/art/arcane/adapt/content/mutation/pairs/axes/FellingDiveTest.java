package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Kinetics, second ability: Felling Dive turns a long sneaking fall into a wider, harder smash. */
class FellingDiveTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillKinetics.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aDeepDiveReachesPastTheNormalSmash() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 3);
    FakeLiving far = beyondRadius(2.5D);

    dive(10F);

    assertThat(far.damageTaken()).isPositive();
  }

  @Test
  void theDiveSpeedsTheFall() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 1);
    airborne();
    axes.bench.player.setVelocity(new Vec3(0D, -0.5D, 0D));

    move();

    assertThat(axes.bench.player.velocity().y()).isLessThan(-0.5D);
  }

  @Test
  void aSmashWithoutADiveKeepsItsReach() {
    axes.bench.ability("axes", "kinetics", AbilitySlot.SECOND, 3);
    FakeLiving far = beyondRadius(2.5D);

    axes.smash();

    assertThat(far.damageTaken()).isZero();
  }

  private void dive(float fall) {
    airborne();
    axes.bench.player.setFallDistance(fall);
    axes.bench.player.setVelocity(new Vec3(0D, -1D, 0D));
    move();
    axes.bench.player.setOnGround(true);
    move();
  }

  private void airborne() {
    axes.bench.player.setOnGround(false);
    axes.bench.player.setSneaking(true);
    axes.bench.adapt.post(new PlayerToggleSneakEvent(axes.bench.player, true));
  }

  private void move() {
    Loc at = axes.bench.player.location();
    axes.bench.adapt.post(new PlayerMoveEvent(axes.bench.player, at, at));
  }

  private FakeLiving beyondRadius(double beyond) {
    double radius = SmashLanding.numbers(axes.bench.player).radius();
    return MutationKit.zombie(axes.bench.world, 0.5D + radius + beyond, 61D, 0.5D);
  }
}
