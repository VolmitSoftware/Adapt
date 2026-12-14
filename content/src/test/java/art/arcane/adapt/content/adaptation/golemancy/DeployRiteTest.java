package art.arcane.adapt.content.adaptation.golemancy;

import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.platform.entity.display.DisplayRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** The deploy statue on a fake world: the closed cube lands, rattles and bursts open round the golem, or caves in. */
class DeployRiteTest {
  private static final Id PLATE = Id.minecraft("iron_block");
  private static final Id IRON_HIT = Id.minecraft("block.metal.hit");

  private StatueStage stage;

  @BeforeEach
  void stage() {
    stage = new StatueStage();
  }

  @AfterEach
  void clear() {
    stage.close();
  }

  @Test
  void theStatueStandsAtOnceLandsRattlesTwiceAndBurstsOpenAsTheGolemWakes() {
    stage.run("", () -> {
      DeployRite rite = open();
      assertThat(stage.displays).hasSize(6);
      DisplayRef cube = stage.displays.getFirst();
      Transform standing = stage.standsAt(cube, 0);
      assertThat(standing.scale().x()).isCloseTo(1D, within(1.0E-6D));
      rite.wake(stage.golem);
      stage.runUntil(80);
    });

    InOrder golem = inOrder(stage.golem);
    golem.verify(stage.golem).setAware(false);
    golem.verify(stage.golem).setInvisible(true);
    golem.verify(stage.golem).setInvisible(false);
    golem.verify(stage.golem).setAware(true);
    golem.verify(stage.golem).lookAt(any(Loc.class));
    assertThat(stage.heard(IRON_HIT)).extracting(StatueStage.Heard::tick).containsExactly(8, 10);
    assertThat(stage.heard(IRON_HIT)).extracting(StatueStage.Heard::pitch).containsExactly(1.2F, 1.4F);
    int burst = stage.heard(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE).getFirst().tick();
    assertThat(burst).isEqualTo(12);
    assertThat(stage.heard(Sounds.BLOCK_AMETHYST_BLOCK_CHIME)).extracting(StatueStage.Heard::tick).containsExactly(burst + DeployRite.CHIME - PackBeats.STEP);
    DisplayRef cube = stage.displays.getFirst();
    assertThat(StatueStage.visible(stage.standsAt(cube, burst))).isFalse();
    for (int face = 1; face <= 4; face++) {
      DisplayRef plate = stage.displays.get(face);
      List<StatueStage.Pose> sent = stage.poses.get(plate);
      assertThat(sent.getFirst().tick()).isZero();
      assertThat(insideTheCube(sent.getFirst().pose())).as("the plates wait inside the cube").isTrue();
      assertThat(sent.get(1).tick()).as("the plates start out on the burst tick").isEqualTo(burst);
      assertThat(sent.get(1).ease()).isEqualTo(PackBeats.STEP);
      assertThat(sent.stream().filter((StatueStage.Pose pose) -> pose.tick() > 0).allMatch((StatueStage.Pose pose) -> pose.ease() > 0))
          .as("the plates are never snapped once shown").isTrue();
      assertThat(StatueStage.visible(stage.standsAt(plate, burst + DeployRite.FALL))).isFalse();
    }
    for (int tick = 0; tick < burst + DeployRite.FALL - 2; tick++) {
      assertThat(stage.anyShownAt(tick)).as("something shows at tick %s", tick).isTrue();
    }
    assertEverythingRemoved();
  }

  @Test
  void aVoidCoreRattlesOnceThenCavesInWithSmoke() {
    stage.run("", () -> {
      open().crumble();
      stage.runUntil(80);
    });

    assertThat(stage.heard(IRON_HIT)).extracting(StatueStage.Heard::tick).containsExactly(8);
    assertThat(stage.heard(Sounds.BLOCK_FIRE_EXTINGUISH)).extracting(StatueStage.Heard::tick).containsExactly(10);
    assertThat(stage.heard(Id.minecraft("block.deepslate.break"))).extracting(StatueStage.Heard::tick).containsExactly(10 + 1);
    assertThat(stage.heard(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE)).isEmpty();
    verify(stage.golem, never()).setInvisible(false);
    assertEverythingRemoved();
  }

  @Test
  void cancellingRemovesTheStatueAtOnce() {
    stage.run("", () -> {
      DeployRite rite = open();
      rite.cancel();
    });

    assertThat(stage.displays).hasSize(6);
    assertEverythingRemoved();
  }

  @Test
  void withEffectsOffTheGolemStandsAtOnceAndTheVoidCoreOnlySmokes() {
    org.mockito.Mockito.when(stage.owner.areParticlesEnabled()).thenReturn(false);
    stage.run("", () -> {
      DeployRite rite = open();
      rite.wake(stage.golem);
      rite.crumble();
      stage.runUntil(40);
    });

    assertThat(stage.displays).isEmpty();
    verify(stage.golem, never()).setAware(false);
    assertThat(stage.heard(Sounds.BLOCK_RESPAWN_ANCHOR_CHARGE)).hasSize(1);
    assertThat(stage.heard(Sounds.BLOCK_FIRE_EXTINGUISH)).hasSize(1);
  }

  @Test
  void theLandingSquashesAndReturnsAndTheRockSwingsBothWaysToRest() {
    assertThat(DeployRite.landed(0).y()).isCloseTo(1D, within(1.0E-9D));
    assertThat(DeployRite.landed(2).y()).isCloseTo(0.92D, within(1.0E-9D));
    assertThat(DeployRite.landed(4).y()).isCloseTo(1D, within(1.0E-9D));
    assertThat(DeployRite.rock(6, true)).isCloseTo(4D, within(1.0E-9D));
    assertThat(DeployRite.rock(8, true)).isCloseTo(-4D, within(1.0E-9D));
    assertThat(DeployRite.rock(10, true)).isCloseTo(0D, within(1.0E-9D));
    assertThat(DeployRite.rock(8, false)).isCloseTo(0D, within(1.0E-9D));
    assertThat(DeployRite.burstSide(0).out()).isCloseTo(PackPlates.FACE, within(1.0E-9D));
    assertThat(DeployRite.burstSide(DeployRite.BURST).tip()).isCloseTo(35D, within(1.0E-9D));
    assertThat(DeployRite.burstSide(DeployRite.FALL).size()).isCloseTo(0D, within(1.0E-9D));
    assertThat(DeployRite.caveSide(8).size()).isCloseTo(0D, within(1.0E-9D));
  }

  private DeployRite open() {
    return DeployRite.open(stage.owner, stage.player, GolemBody.IRON, PLATE, new Loc(stage.world, 0.5D, 64D, 0.5D), 180D);
  }

  /** Whether a plate's corners all sit inside the cube rocked as far as it rocks, so the cube hides it. */
  private static boolean insideTheCube(Transform pose) {
    double rock = Math.toRadians(4D);
    for (int corner = 0; corner < 8; corner++) {
      Vec3 local = new Vec3(corner & 1, (corner >> 1) & 1, (corner >> 2) & 1).multiply(pose.scale());
      Vec3 at = pose.translation().add(DisplayRig.rotate(pose.leftRotation(), local));
      double x = at.x();
      double y = at.y();
      for (double angle : new double[]{rock, -rock}) {
        double unx = (x * Math.cos(angle)) + (y * Math.sin(angle));
        double uny = (-x * Math.sin(angle)) + (y * Math.cos(angle));
        if (Math.abs(unx) >= 0.5D || uny <= 0D || uny >= 0.92D || Math.abs(at.z()) >= 0.5D) {
          return false;
        }
      }
    }
    return true;
  }

  private void assertEverythingRemoved() {
    assertThat(stage.displays).isNotEmpty();
    for (DisplayRef display : stage.displays) {
      verify(display).remove();
    }
  }
}
