package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.AfterHit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Rift, third ability: Return Rift sends a sidestepped shot out behind its shooter. */
class ReturnRiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillRift.class));
    AgilityParents.catReflexesAlwaysDodge(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDodgedArrowReturnsBehindTheShooterFlyingAtIt() {
    learn(1);
    bench.player.setSprinting(true);
    FakeLiving skeleton = skeleton(10.5D);
    FakeProjectile arrow = shoot(skeleton).arrow;
    bench.advance(2);

    assertThat(arrow.location().z()).isGreaterThan(skeleton.location().z() + 1D);
    assertThat(arrow.velocity().z()).isNegative();
    assertThat(arrow.shooter()).isEqualTo(bench.player);
  }

  @Test
  void aGhastsFireballComesOutBehindItThoughTheHitSpentIt() {
    learn(1);
    bench.player.setSprinting(true);
    FakeLiving ghast = bench.world.add(new Ghast(new Loc(bench.world, 0.5D, SignatureBench.Y, 20.5D, 180F, 0F)));
    FakeProjectile fireball = bench.world.add(new FakeProjectile(Id.minecraft("fireball"), bench.player.location()));
    fireball.setShooter(ghast);
    bench.adapt.post(new EntityDamageByEntityEvent(bench.player, fireball, ghast, DamageCause.PROJECTILE,
        Id.minecraft("fireball"), 6D, false, FinalDamage.IDENTITY));
    AfterHit.burst(bench, fireball);
    bench.advance(2);

    FakeProjectile back = AfterHit.only(bench, "fireball");
    assertThat(back.shooter()).isEqualTo(bench.player);
    assertThat(back.location().z()).as("clear of the ghast's own body").isGreaterThan(ghast.boundingBox().maxZ());
    assertThat(back.velocity().z()).isNegative();
  }

  @Test
  void aShotThatLandsOrIsNotSprintedIsNotReturned() {
    learn(1);
    bench.player.setSprinting(false);
    FakeLiving skeleton = skeleton(10.5D);
    Shot shot = shoot(skeleton);
    bench.advance(2);

    assertThat(shot.arrow.location().z()).isEqualTo(bench.player.location().z());
    assertThat(shot.arrow.shooter()).isEqualTo(skeleton);
  }

  @Test
  void aBossProjectileIsDodgedButNeverReturned() {
    learn(1);
    bench.player.setSprinting(true);
    FakeLiving wither = skeleton(10.5D);
    wither.trait(EntityTrait.BOSS);
    Shot shot = shoot(wither);
    bench.advance(2);

    assertThat(shot.event.isCancelled()).isTrue();
    assertThat(shot.arrow.location().z()).isEqualTo(bench.player.location().z());
  }

  @Test
  void aPlayersShotReturnsOnlyWithinTwentyFourBlocksAndTheDamageScalesByLevel() {
    learn(1);
    ReturnRift rift = bench.handler("agility", "rift", AbilitySlot.THIRD, ReturnRift.class);
    assertThat(ReturnRift.byLevel(rift.getConfig().damageMultiplierByLevel, 1)).isEqualTo(1.25D);
    assertThat(ReturnRift.byLevel(rift.getConfig().damageMultiplierByLevel, 3)).isEqualTo(2D);
    assertThat(rift.getConfig().playerMultiplier).isEqualTo(1D);

    bench.player.setSprinting(true);
    FakeLiving far = skeleton(40.5D);
    Shot shot = shoot(far);
    bench.advance(2);

    assertThat(shot.arrow.location().z()).isEqualTo(bench.player.location().z());
    assertThat(rift.getConfig().maxShooterDistance).isEqualTo(32D);
    assertThat(rift.getConfig().playerMaxDistance).isEqualTo(24D);
  }

  @Test
  void aReturnedSkeletonArrowKeepsItsPickupRule() {
    learn(1);
    bench.player.setSprinting(true);
    FakeLiving skeleton = skeleton(10.5D);
    Shot shot = new Shot(skeleton);
    shot.arrow.setPickupRule(ArrowPickup.DISALLOWED);
    shot.fire();
    bench.advance(2);

    assertThat(shot.arrow.pickupRule()).isEqualTo(ArrowPickup.DISALLOWED);
    assertThat(shot.arrow.location().z()).isGreaterThan(skeleton.location().z());
  }

  @Test
  void aShooterOutOfRangeGetsNothing() {
    learn(1);
    bench.player.setSprinting(true);
    FakeLiving skeleton = skeleton(10.5D);
    ReturnRift rift = bench.handler("agility", "rift", AbilitySlot.THIRD, ReturnRift.class);
    rift.getConfig().maxShooterDistance = 5D;
    Shot shot = shoot(skeleton);
    bench.advance(2);

    assertThat(shot.arrow.location().z()).isEqualTo(bench.player.location().z());
  }

  private FakeLiving skeleton(double z) {
    return bench.world.add(new FakeLiving(Id.minecraft("skeleton"), new Loc(bench.world, 0.5D, SignatureBench.Y, z, 180F, 0F)));
  }

  private Shot shoot(FakeLiving shooter) {
    Shot shot = new Shot(shooter);
    shot.fire();
    return shot;
  }

  private void learn(int level) {
    bench.ability("agility", "rift", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }

  private static final class Ghast extends FakeLiving {
    Ghast(Loc at) {
      super(Id.minecraft("ghast"), at);
    }

    @Override
    public double width() {
      return 4D;
    }

    @Override
    public double height() {
      return 4D;
    }
  }

  private final class Shot {
    final FakeProjectile arrow;
    final FakeLiving shooter;
    EntityDamageByEntityEvent event;

    Shot(FakeLiving shooter) {
      this.shooter = shooter;
      arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"), bench.player.location()));
      arrow.setShooter(shooter);
    }

    void fire() {
      event = bench.adapt.post(new EntityDamageByEntityEvent(bench.player, arrow, shooter, DamageCause.PROJECTILE,
          Id.minecraft("arrow"), 4D, false, FinalDamage.IDENTITY));
    }
  }
}
