package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.content.adaptation.ranged.upgraded.Quiver;
import art.arcane.adapt.content.adaptation.ranged.upgraded.Stormshot;
import art.arcane.adapt.content.item.BoundSnowBall;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.world.AdaptPlayer;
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

/** Ricochet Bolt's Bukkit bounce: the old projectile's hit is spent, eggs and spent bombs never bounce, the copy keeps Stormshot. */
class RicochetBounceTest {
  private static final int WALL_X = 4;
  private static final double Y = 62.5D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    RangedRicochetBolt ricochet = adapt.core().getAdaptServer().getSkillRegistry().getSkill("ranged").getAdaptations().stream()
        .filter(RangedRicochetBolt.class::isInstance).map(RangedRicochetBolt.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("ranged").setAdaptation(ricochet, ricochet.getMaxLevel());
    platform.world().set(WALL_X, (int) Math.floor(Y), 0, "stone");
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBounceSpendsTheOldShotsHit() {
    FakeProjectile arrow = launched("arrow");

    ProjectileHitEvent hit = hitWall(arrow);

    assertThat(copies(arrow)).hasSize(1);
    assertThat(hit.isCancelled()).isTrue();
  }

  @Test
  void anEggIsLeftToBreakOnTheWall() {
    FakeProjectile egg = launched("egg");

    ProjectileHitEvent hit = hitWall(egg);

    assertThat(copies(egg)).isEmpty();
    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void theCopyKeepsTheStormshotLevelHitsAndQuiverReturn() {
    FakeProjectile source = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, Y, 0.5D)));
    FakeProjectile copy = platform.world().add(new FakeProjectile(Id.minecraft("arrow"), new Loc(platform.world(), 0.5D, Y, 0.5D)));
    Stormshot.Carry storm = new Stormshot.Carry(2, 1, Quiver.Kind.SPECTRAL);
    storm.apply(source);

    RicochetCarriedState.capture(source).apply(copy);

    assertThat(Stormshot.STORM_LEVEL.get(copy)).isEqualTo(2);
    assertThat(Stormshot.Carry.of(copy)).isEqualTo(storm);
  }

  @Test
  void aShotAnotherHandlerAlreadyRemovedIsNotBounced() {
    FakeProjectile arrow = launched("arrow");
    arrow.remove();

    hitWall(arrow);

    assertThat(copies(arrow)).isEmpty();
  }

  @Test
  void aWebBombLandsOnceAndIsNeverBounced() {
    RangedWebBomb bomb = adapt.core().getAdaptServer().getSkillRegistry().getSkill("ranged").getAdaptations().stream()
        .filter(RangedWebBomb.class::isInstance).map(RangedWebBomb.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("ranged").setAdaptation(bomb, bomb.getMaxLevel());
    FakeProjectile snowball = platform.world().add(new FakeProjectile(Id.minecraft("snowball"),
        new Loc(platform.world(), WALL_X - 0.05D, Y, 0.5D)));
    snowball.setItem(BoundSnowBall.create(new BoundSnowBall.Data(null)));
    snowball.setShooter(player);
    snowball.setVelocity(new Vec3(1.5D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(snowball));

    ProjectileHitEvent hit = hitWall(snowball);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(copies(snowball)).isEmpty();
  }

  @Test
  void aBouncedCopyIsNotAFreshShot() {
    FakeProjectile arrow = launched("arrow");

    hitWall(arrow);

    assertThat(copies(arrow)).singleElement().satisfies((ProjectileRef copy) ->
        assertThat(RangedProjectiles.isCopy(copy)).isTrue());
    assertThat(RangedProjectiles.isCopy(arrow)).isFalse();
  }

  private FakeProjectile launched(String type) {
    FakeProjectile shot = platform.world().add(new FakeProjectile(Id.minecraft(type), new Loc(platform.world(), WALL_X - 0.05D, Y, 0.5D)));
    shot.setShooter(player);
    shot.setVelocity(new Vec3(1.5D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(shot));
    return shot;
  }

  private ProjectileHitEvent hitWall(FakeProjectile shot) {
    return adapt.post(new ProjectileHitEvent(shot, null, platform.world().blockAt(WALL_X, (int) Math.floor(Y), 0), BlockFace.WEST));
  }

  private List<ProjectileRef> copies(FakeProjectile original) {
    return platform.world().entities().stream()
        .filter((EntityRef entity) -> entity instanceof ProjectileRef && entity != original && entity.isValid())
        .map(ProjectileRef.class::cast).toList();
  }
}
