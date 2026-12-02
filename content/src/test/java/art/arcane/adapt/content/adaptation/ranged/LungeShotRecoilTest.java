package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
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

/** Lunge Shot kicks an airborne archer once per shot, however many arrows the shot puts in the air. */
class LungeShotRecoilTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private RangedRicochetBolt ricochet;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    AdaptPlayer profile = adapt.join(player);
    RangedLungeShot lunge = adaptation(RangedLungeShot.class);
    ricochet = adaptation(RangedRicochetBolt.class);
    profile.getData().getSkillLine("ranged").setAdaptation(lunge, 3);
    player.setOnGround(false);
    player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMultishotVolleyKicksOnce() {
    launch(arrow());
    Vec3 single = player.velocity();
    assertThat(single.lengthSquared()).isPositive();

    launch(arrow());
    launch(arrow());

    assertThat(player.velocity()).isEqualTo(single);
  }

  @Test
  void aRicochetCopyDoesNotKickAgain() {
    platform.scheduler().advance(5);
    FakeProjectile copy = arrow();
    ricochet.applyRicochetState(copy, 1, 3, 0D);

    launch(copy);

    assertThat(player.velocity().lengthSquared()).isZero();
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    return arrow;
  }

  private void launch(FakeProjectile arrow) {
    adapt.post(new ProjectileLaunchEvent(arrow));
  }

  private <A> A adaptation(Class<A> type) {
    return adapt.core().getAdaptServer().getSkillRegistry().getSkill("ranged").getAdaptations().stream()
        .filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
  }
}
