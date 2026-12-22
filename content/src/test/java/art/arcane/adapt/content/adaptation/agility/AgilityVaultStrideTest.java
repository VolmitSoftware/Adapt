package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.RecordingFx;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** A vault lifts the runner, plants a hand on the rail and throws them over it at running speed. */
class AgilityVaultStrideTest {
  private static final double SPRINT_JUMP = 0.36D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private final List<AdaptEffectEvent> cues = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.host().tagBlocks(Id.minecraft("fences"), Id.minecraft("oak_fence"));
    player = platform.player("Runner", 0.5D, 61D, 0.5D);
    player.setOnGround(true);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    AdaptPlayer profile = adapt.join(player);
    AgilityVault vault = (AgilityVault) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(Id.adapt("agility/vault"));
    profile.getData().getSkillLine("agility").setAdaptation(vault, 1);
    platform.world().set(2, 61, 0, "oak_fence");
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
    adapt.bus().register(this, AdaptEffectEvent.class, cues::add);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theLiftKeepsTheRunnersOwnPace() {
    jump(SPRINT_JUMP);
    platform.scheduler().advance(1);

    assertThat(player.velocity().x()).isCloseTo(SPRINT_JUMP, within(1.0E-9D));
    assertThat(player.velocity().z()).isZero();
    assertThat(player.velocity().y()).isGreaterThan(0.42D);
  }

  @Test
  void theHandPlantThrowsTheRunnerOverTheRailWithoutLosingSpeed() {
    jump(SPRINT_JUMP);
    platform.scheduler().advance(1);
    player.setMovement(Vec3.ZERO.withY(0.3D));
    player.setVelocity(Vec3.ZERO.withY(0.3D));
    int heard = player.heardSounds().size();
    platform.fx().clear();

    platform.scheduler().advance(AgilityVault.MAX_PLANT_DELAY);

    assertThat(player.velocity().x()).isCloseTo(SPRINT_JUMP, within(1.0E-9D));
    assertThat(player.velocity().z()).isZero();
    assertThat(cues).singleElement().satisfies((AdaptEffectEvent cue) -> {
      assertThat(cue.cue()).isEqualTo(Id.adapt("agility/vault"));
      assertThat(cue.args().id("block", null)).isEqualTo(Id.minecraft("oak_fence"));
      assertThat(cue.args().vector("rail", Vec3.ZERO)).isEqualTo(new Vec3(2.3D, 62D, 0.5D));
    });
    assertThat(player.heardSounds().subList(heard, player.heardSounds().size()))
        .containsExactly(Sounds.ITEM_ARMOR_EQUIP_LEATHER);
    assertThat(platform.fx().particles()).isNotEmpty()
        .allSatisfy((RecordingFx.Particle p) -> {
          assertThat(p.x()).isBetween(2.0D, 3.0D);
          assertThat(p.y()).isCloseTo(62.0D, within(0.2D));
        });
  }

  @Test
  void aWalkingVaultIsStillCarriedOverAtThePlantSpeed() {
    jump(0.2D);
    platform.scheduler().advance(1 + AgilityVault.MAX_PLANT_DELAY);

    assertThat(player.velocity().x()).isCloseTo(new AgilityVault.Config().plantSpeed, within(1.0E-9D));
  }

  @Test
  void aRunnerWhoLandedBeforeThePlantIsNotThrown() {
    jump(SPRINT_JUMP);
    platform.scheduler().advance(1);
    player.setOnGround(true);
    player.setVelocity(Vec3.ZERO);
    platform.fx().clear();

    platform.scheduler().advance(AgilityVault.MAX_PLANT_DELAY);

    assertThat(player.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(cues).isEmpty();
  }

  @Test
  void thePlantWaitsUntilTheFeetClearTheRail() {
    double lift = AgilityVault.correctedVerticalVelocity(0.42D, 0.42D, 1.75D);
    int plant = AgilityVault.plantDelay(0.42D, lift, 1.55D);
    double rise = 0.42D;
    double v = lift;
    for (int tick = 1; tick <= plant; tick++) {
      rise += v;
      v = AgilityJumpPhysics.nextVerticalVelocity(v);
      if (tick < plant) {
        assertThat(rise).isLessThan(1.55D);
      }
    }
    assertThat(rise).isGreaterThanOrEqualTo(1.55D);
    assertThat(AgilityVault.plantDelay(0.0D, 0.1D, 1.55D)).isLessThanOrEqualTo(AgilityVault.MAX_PLANT_DELAY);
  }

  private void jump(double speed) {
    Loc from = new Loc(platform.world(), 0.5D, 61D, 0.5D);
    player.setSprinting(true);
    player.setMovement(new Vec3(speed, 0.42D, 0D));
    adapt.post(new PlayerJumpEvent(player, from, new Loc(platform.world(), 0.5D + speed, 61.42D, 0.5D)));
    player.setOnGround(false);
  }
}
