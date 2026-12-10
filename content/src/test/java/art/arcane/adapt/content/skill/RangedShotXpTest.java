package art.arcane.adapt.content.skill;

import art.arcane.adapt.content.adaptation.ranged.RangedPiercing;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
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

/** Ranged pays for arrows that land on a creature, never for loosing one, so an Infinity bow fired at the ground earns nothing. */
class RangedShotXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Archer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRanged.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anArrowThatHitsNothingPaysNoRangedXp() {
    adapt.post(new ProjectileLaunchEvent(arrow()));
    platform.scheduler().advance(2);

    assertThat(requested("")).isZero();
  }

  @Test
  void anArrowThatHitsACreaturePaysTheShotXp() {
    FakeProjectile arrow = arrow();
    adapt.post(new ProjectileLaunchEvent(arrow));
    adapt.post(hit(zombie(5D), arrow));
    platform.scheduler().advance(2);

    assertThat(requested("shoot")).isPositive();
  }

  @Test
  void piercingPaysNothingForALaunch() {
    RangedPiercing piercing = learnPiercing();

    adapt.post(new ProjectileLaunchEvent(arrow()));
    platform.scheduler().advance(2);

    assertThat(XpPaid.by(profile, piercing)).isZero();
  }

  @Test
  void piercingPaysWhenTheArrowPassesThroughIntoASecondCreature() {
    RangedPiercing piercing = learnPiercing();
    FakeProjectile arrow = arrow();
    adapt.post(new ProjectileLaunchEvent(arrow));
    adapt.post(hit(zombie(5D), arrow));
    adapt.post(hit(zombie(7D), arrow));
    platform.scheduler().advance(2);

    assertThat(XpPaid.by(profile, piercing)).isPositive();
  }

  private RangedPiercing learnPiercing() {
    RangedPiercing piercing = (RangedPiercing) registry.getAdaptation(RangedPiercing.ID);
    profile.getData().getSkillLine("ranged").setAdaptation(piercing, 1);
    return piercing;
  }

  /** XP the Ranged skill asked to pay from sources whose name contains {@code source}, before freshness and pooling. */
  private double requested(String source) {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot snapshot : profile.getData().getXpEarnings().snapshot()) {
      if (snapshot.source().contains(source)) {
        requested += snapshot.requested();
      }
    }
    return requested;
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = new FakeProjectile(Id.minecraft("arrow"), player.eyeLocation());
    arrow.setShooter(player);
    platform.world().add(arrow);
    return arrow;
  }

  private FakeLiving zombie(double x) {
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), x, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    platform.world().add(zombie);
    platform.host().track(zombie);
    return zombie;
  }

  private EntityDamageByEntityEvent hit(FakeLiving victim, FakeProjectile arrow) {
    return new EntityDamageByEntityEvent(victim, arrow, player, DamageCause.PROJECTILE, Id.minecraft("arrow"), 4D,
        false, FinalDamage.IDENTITY);
  }
}
