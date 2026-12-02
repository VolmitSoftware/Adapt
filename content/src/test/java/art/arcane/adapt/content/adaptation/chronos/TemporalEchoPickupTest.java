package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Temporal Echo: the echoed arrow is the archer's shot but never an arrow anyone can pick up; an echo pearl never lands. */
class TemporalEchoPickupTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillChronos.class));
    AdaptPlayer profile = adapt.join(player);
    ChronosTemporalEcho echo = adapt.core().getAdaptServer().getSkillRegistry().getSkill("chronos").getAdaptations().stream()
        .filter(ChronosTemporalEcho.class::isInstance).map(ChronosTemporalEcho.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("chronos").setAdaptation(echo, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anEchoedArrowCannotBePickedUp() {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(arrow));
    platform.scheduler().advance(40);

    List<ProjectileRef> echoes = platform.world().entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef && entity != arrow)
        .map(ProjectileRef.class::cast).toList();
    assertThat(echoes).singleElement().satisfies((ProjectileRef echo) -> {
      assertThat(echo.shooter()).isSameAs(player);
      assertThat(echo.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    });
  }

  @Test
  void anEchoPearlsHitIsSpentSoNoOtherHandlerLandsIt() {
    FakeProjectile pearl = platform.world().add(new FakeProjectile(Id.minecraft("ender_pearl"), new Loc(platform.world(), 0.5D, 62.5D, 0.5D)));
    pearl.setShooter(player);
    pearl.setVelocity(new Vec3(2D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(pearl));
    platform.scheduler().advance(40);
    ProjectileRef echo = platform.world().entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef && entity != pearl)
        .map(ProjectileRef.class::cast).findFirst().orElseThrow();
    platform.world().set(4, 62, 0, "stone");

    ProjectileHitEvent hit = adapt.post(new ProjectileHitEvent(echo, null, platform.world().blockAt(4, 62, 0), BlockFace.WEST));

    assertThat(hit.isCancelled()).isTrue();
    assertThat(echo.isValid()).isFalse();
  }
}
