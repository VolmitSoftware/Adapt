package art.arcane.adapt.content.adaptation.ranged;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RangedMasterworkRuntimeTest {
  private static final DataKey<Byte> RECOVERY_KEY = DataKey.adapt("arrow-recovery", DataCodecs.BYTE);
  private static final Id ARROW = Id.minecraft("arrow");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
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
  void aMasterworkedArrowStuckInABlockReturnsToTheShooter() {
    learn(RangedArrowRecovery.class, 1);
    masterwork();
    FakeProjectile arrow = stuckArrow();

    adapt.post(new ProjectileHitEvent(arrow, null, world.blockAt(5, 60, 0), null));
    platform.scheduler().advance(2);

    assertThat(arrow.isValid()).isFalse();
    assertThat(player.inventory().contains(ARROW, 1)).isTrue();
  }

  @Test
  void aMasterworkedArrowStuckOutOfReachStaysInTheWorld() {
    learn(RangedArrowRecovery.class, 1);
    masterwork();
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 40D, 61D, 0.5D)));
    arrow.setShooter(player);
    arrow.setPickupRule(ArrowPickup.ALLOWED);
    arrow.data().set(RECOVERY_KEY, (byte) 1);

    adapt.post(new ProjectileHitEvent(arrow, null, world.blockAt(40, 60, 0), null));
    platform.scheduler().advance(2);

    assertThat(arrow.isValid()).isTrue();
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
    assertThat(player.inventory().contains(ARROW, 1)).isFalse();
  }

  @Test
  void anArrowStuckInABlockStaysForPickupWithoutMasterwork() {
    learn(RangedArrowRecovery.class, 1);
    FakeProjectile arrow = stuckArrow();

    adapt.post(new ProjectileHitEvent(arrow, null, world.blockAt(5, 60, 0), null));
    platform.scheduler().advance(2);

    assertThat(arrow.isValid()).isTrue();
    assertThat(arrow.pickupRule()).isEqualTo(ArrowPickup.ALLOWED);
    assertThat(player.inventory().contains(ARROW, 1)).isFalse();
  }

  @Test
  void aMasterworkedPiercingArrowHitsEachLaterCreatureHarder() {
    learn(RangedPiercing.class, 3);
    masterwork();
    FakeProjectile arrow = piercingArrow();

    double first = hit(creeper(3D), arrow, 4D).damage();
    double second = hit(creeper(4D), arrow, 4D).damage();

    assertThat(first).isEqualTo(4D);
    assertThat(second).isGreaterThan(4D);
  }

  @Test
  void aPiercingArrowKeepsItsDamageWithoutMasterwork() {
    learn(RangedPiercing.class, 3);
    FakeProjectile arrow = piercingArrow();

    hit(creeper(3D), arrow, 4D);

    assertThat(hit(creeper(4D), arrow, 4D).damage()).isEqualTo(4D);
  }

  @Test
  void aMasterworkedLungeShotKicksPastItsMaxLevel() {
    learn(RangedLungeShot.class, 3);
    double plain = lungeKick();

    masterwork();
    platform.scheduler().advance(1);

    assertThat(lungeKick()).isGreaterThan(plain);
  }

  private double lungeKick() {
    player.setOnGround(false);
    player.setVelocity(Vec3.ZERO);
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 0.5D, 62.5D, 0.5D)));
    arrow.setShooter(player);
    arrow.setVelocity(new Vec3(2D, 0D, 0D));
    adapt.post(new ProjectileLaunchEvent(arrow));
    return player.velocity().length();
  }

  private FakeProjectile stuckArrow() {
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 5D, 61D, 0.5D)));
    arrow.setShooter(player);
    arrow.setPickupRule(ArrowPickup.ALLOWED);
    arrow.data().set(RECOVERY_KEY, (byte) 1);
    return arrow;
  }

  private FakeProjectile piercingArrow() {
    FakeProjectile arrow = world.add(new FakeProjectile(ARROW, new Loc(world, 2D, 61D, 0.5D)));
    arrow.setShooter(player);
    arrow.setPierceLevel(3);
    RangedPiercing.applyPiercingState(arrow, true, 0);
    return arrow;
  }

  private FakeLiving creeper(double x) {
    FakeLiving creeper = world.add(new FakeLiving(Id.minecraft("creeper"), new Loc(world, x, 61D, 0.5D)));
    creeper.trait(EntityTrait.MONSTER);
    creeper.trait(EntityTrait.ENEMY);
    return creeper;
  }

  private EntityDamageByEntityEvent hit(FakeLiving target, FakeProjectile arrow, double damage) {
    return adapt.post(new EntityDamageByEntityEvent(target, arrow, player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), damage, false, FinalDamage.IDENTITY));
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("ranged");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), registry.getSkill("ranged")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }

  private <A extends Adaptation<?>> void learn(Class<A> type, int level) {
    A adaptation = registry.getSkill("ranged").getAdaptations().stream().filter(type::isInstance).map(type::cast)
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("ranged").setAdaptation(adaptation, level);
  }
}
