package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Ranged, second ability: Recoil Throw pushes you back on a midair throw. */
class RecoilThrowTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillRanged.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anArrowShredsAndOnlySplitsOnceBehindFullyShreddedPrey() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 3);
    axes.learn("axes", Worldsplitter.ID, Worldsplitter.class, 1);
    SunderingCleave cleave = axes.learn("axes", SunderingCleave.ID, SunderingCleave.class, 3);
    FakeLiving first = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
    FakeLiving rear = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D);
    FakeLiving offAxis = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 2.5D);
    FakeProjectile arrow = axes.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), first.location()));
    arrow.trait(EntityTrait.ARROW);
    arrow.setShooter(axes.bench.player);
    arrow.setVelocity(new Vec3(0D, 0D, 1D));
    shoot(first, arrow);
    assertThat(cleave.stacks(axes.bench.player, first)).isOne();
    assertThat(rear.damageTaken()).isZero();
    cleave.shred(axes.bench.player, first, 10);
    shoot(first, arrow);
    shoot(first, arrow);
    assertThat(rear.damageTaken()).isEqualTo(9D);
    assertThat(cleave.stacks(axes.bench.player, rear)).isOne();
    assertThat(offAxis.damageTaken()).isZero();
  }

  private void shoot(FakeLiving target, FakeProjectile arrow) {
    axes.bench.adapt.post(new EntityDamageByEntityEvent(target, arrow, axes.bench.player,
        DamageCause.PROJECTILE, Id.minecraft("arrow"), 10D, false, FinalDamage.IDENTITY));
  }

  @Test
  void aMidairThrowPushesYouBack() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 1);
    axes.bench.player.setOnGround(false);

    throwAxe();

    assertThat(axes.bench.player.velocity().z()).isNegative();
  }

  @Test
  void theTopLevelPushesTwiceAsFarAsTheFirst() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 3);
    axes.bench.player.setOnGround(false);

    throwAxe();

    RecoilThrow recoil = axes.bench.handler("axes", "ranged", AbilitySlot.SECOND, RecoilThrow.class);
    assertThat(recoil.getConfig().pushShareByLevel[2] / recoil.getConfig().pushShareByLevel[0]).isEqualTo(2D);
    assertThat(axes.bench.player.velocity().z()).isNegative();
  }

  @Test
  void aThrowFromTheGroundPushesNothing() {
    axes.bench.ability("axes", "ranged", AbilitySlot.SECOND, 3);

    throwAxe();

    assertThat(axes.bench.player.velocity().z()).isZero();
  }

  private void throwAxe() {
    axes.thrown("iron_axe");
    axes.bench.adapt.post(new PlayerInteractEvent(axes.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        FakeItem.empty(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
