package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Fetch Shot still returns the shooter's own drops, but only drops they did not throw count and pay. */
class RangedFetchShotXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RangedFetchShot fetchShot;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    fetchShot = (RangedFetchShot) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RangedFetchShot.ID);
    profile.getData().getSkillLine("ranged").setAdaptation(fetchShot, 1);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void theShootersOwnDropsComeBackWithoutPaying() {
    ItemEntityRef thrown = platform.world().dropItem(new Vec3(4D, 61D, 0.5D), FakeItem.of("dirt"));
    thrown.setThrower(player.uuid());

    shootAt(new Loc(platform.world(), 4D, 61D, 0.5D));

    assertThat(thrown.isValid()).isFalse();
    assertThat(profile.getData().getStat("ranged.fetch-shot.items-fetched")).isZero();
    assertThat(XpPaid.by(profile, fetchShot)).isZero();
  }

  @Test
  void dropsFromElsewherePay() {
    platform.world().dropItem(new Vec3(4D, 61D, 0.5D), FakeItem.of("dirt"));

    shootAt(new Loc(platform.world(), 4D, 61D, 0.5D));

    assertThat(profile.getData().getStat("ranged.fetch-shot.items-fetched")).isEqualTo(1D);
    assertThat(XpPaid.by(profile, fetchShot)).isPositive();
  }

  private void shootAt(Loc impact) {
    FakeProjectile snowball = new FakeProjectile(Id.minecraft("snowball"), impact);
    snowball.setShooter(player);
    adapt.post(new ProjectileHitEvent(snowball, null, null, null));
    platform.scheduler().advance(20);
  }
}
