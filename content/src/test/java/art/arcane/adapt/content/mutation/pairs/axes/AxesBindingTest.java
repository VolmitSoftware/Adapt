package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeGroundSmash;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

/** Ground Smash and the abilities built on it arm from Sneak while their key follows it, else from their own key. */
class AxesBindingTest {
  @TempDir
  Path data;

  private FakeBindings keys;
  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    keys = FakeBindings.install();
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTaming.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
    axes.bench.ability("axes", "taming", AbilitySlot.SECOND, 1);
  }

  @AfterEach
  void stop() {
    axes.close();
    FakeBindings.uninstall();
  }

  @Test
  void whileTheKeyFollowsSneakTheSneakGestureStillSmashes() {
    axes.smash();
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void reboundTheSneakGestureNoLongerSmashes() {
    keys.rebind(AxesDeclarations.Bindings.GROUND_SMASH);
    axes.smash();
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void reboundTheGroundSmashKeyArmsTheSmashWithoutSneaking() {
    keys.rebind(AxesDeclarations.Bindings.GROUND_SMASH);
    axes.bench.player.setOnGround(false);
    keys.press(axes.bench.player, AxesDeclarations.Bindings.GROUND_SMASH);
    axes.bench.advance(1);
    land();
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isPositive();
  }

  @Test
  void releasingTheReboundKeyInTheAirDisarmsTheSmash() {
    keys.rebind(AxesDeclarations.Bindings.GROUND_SMASH);
    axes.bench.player.setOnGround(false);
    keys.press(axes.bench.player, AxesDeclarations.Bindings.GROUND_SMASH);
    axes.bench.advance(1);
    keys.release(axes.bench.player, AxesDeclarations.Bindings.GROUND_SMASH);
    axes.bench.advance(1);
    axes.bench.player.setSneaking(true);
    axes.bench.adapt.post(new PlayerToggleSneakEvent(axes.bench.player, true));
    land();
    axes.bench.advance(2);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void theGroundSmashKeyIsListedOnTheAdaptationAndItsPairs() {
    LaunchAndSnap launch = axes.bench.handler("axes", "taming", AbilitySlot.SECOND, LaunchAndSnap.class);
    assertThat(AxesDeclarations.Bindings.GROUND_SMASH.owners()).containsExactlyInAnyOrder(
        AxeGroundSmash.ID, Id.adapt("mutated/axes/adapt/pickaxe/signature/first"), launch.getId());
  }

  private void land() {
    axes.bench.player.setOnGround(true);
    Loc at = axes.bench.player.location();
    axes.bench.adapt.post(new PlayerMoveEvent(axes.bench.player, at, at));
  }
}
