package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

class BurningQuiverTest {
  @TempDir
  Path data;

  private NetherBench nether;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillRanged.class, "ranged");
    nether.bench.world.environment(Environment.NORMAL, 0L);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aFireWardLightsTheArrowWithoutSettingTheArcherOnFire() {
    nether.learn(AbilitySlot.FIRST, 3, BurningQuiver.class);
    nether.bench.player.addEffect(EffectInstance.of(Id.minecraft("fire_resistance"), 200, 0));
    assertThat(loose().fireTicks()).isPositive();
    assertThat(nether.bench.player.fireTicks()).isNotPositive();
  }

  @Test
  void aBurningArcherLoosesFireArrowsThatIgnite() {
    nether.learn(AbilitySlot.FIRST, 1, BurningQuiver.class);
    nether.bench.player.setFireTicks(100);
    FakeProjectile arrow = loose();
    FakeLiving zombie = nether.zombie(4D, 0.5D);

    strike(arrow, zombie);
    nether.bench.advance(1);

    assertThat(arrow.fireTicks()).isPositive();
    assertThat(zombie.fireTicks()).isBetween(1, 40);
  }

  @Test
  void fromTheSecondLevelAHitFeedsYou() {
    nether.learn(AbilitySlot.FIRST, 2, BurningQuiver.class);
    nether.bench.player.setFireTicks(100);
    nether.bench.player.setFoodLevel(10);
    FakeProjectile arrow = loose();

    strike(arrow, nether.zombie(4D, 0.5D));

    assertThat(nether.bench.player.foodLevel()).isGreaterThan(10);
  }

  @Test
  void aColdArcherShootsPlainArrows() {
    nether.learn(AbilitySlot.FIRST, 3, BurningQuiver.class);
    FakeProjectile arrow = loose();
    FakeLiving zombie = nether.zombie(4D, 0.5D);

    strike(arrow, zombie);
    nether.bench.advance(1);

    assertThat(zombie.fireTicks()).isZero();
  }

  private FakeProjectile loose() {
    FakeProjectile arrow = nether.bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(nether.bench.world, 0.5D, 62D, 1.5D)));
    arrow.trait(EntityTrait.ARROW);
    arrow.setShooter(nether.bench.player);
    nether.bench.adapt.post(new ProjectileLaunchEvent(arrow));
    return arrow;
  }

  private void strike(FakeProjectile arrow, FakeLiving target) {
    nether.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, nether.bench.player, DamageCause.PROJECTILE,
        Id.minecraft("arrow"), 3D, false, FinalDamage.IDENTITY));
  }
}
