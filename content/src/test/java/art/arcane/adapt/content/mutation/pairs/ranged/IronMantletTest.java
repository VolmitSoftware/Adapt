package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Ranged leading Golemancy, second ability: Iron Mantlet sends your golems into the line of fire. */
class IronMantletTest {
  private static final double Y = SignatureBench.Y;
  private static final Vec3 TOWARD_PLAYER = new Vec3(0D, 0D, -3D);
  private static final double ARROW_DAMAGE = 2D;
  private static final double FULL_STRIKE = 6D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private GolemFixture golems;
  private FakeLiving skeleton;
  private RangedMob golem;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillGolemancy.class));
    archery = new Archery(bench);
    golems = new GolemFixture(bench);
    skeleton = MutationKit.zombie(bench.world, 0.5D, Y, 8.5D);
    golem = golems.golem(2.5D, 4.5D);
    bench.player.setVelocity(Vec3.ZERO);
  }

  @AfterEach
  void stop() {
    golems.close();
    bench.close();
  }

  @Test
  void aGolemNearTheLineTakesAMobArrowAtAReducedShare() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);

    ProjectileHitEvent hit = shoot(skeleton);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(golem.health()).isCloseTo(20D - FULL_STRIKE * 0.5D, within(1.0E-9D));
    assertThat(bench.profile.getData().getStat("ranged.iron-mantlet.intercepts")).isEqualTo(1D);
  }

  @Test
  void theGolemMovesTowardTheLineWhenItInterceptsAndTheArrowIsGone() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    FakeProjectile arrow = arrowFrom(skeleton);

    bench.adapt.post(new ProjectileHitEvent(arrow, bench.player, null, null));

    assertThat(golem.velocity().x()).isLessThan(0D);
    assertThat(arrow.isValid()).isFalse();
  }

  @Test
  void aHigherLevelSparesTheGolemMore() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    bench.kit.learn("ranged", "golemancy", AbilitySlot.SECOND, 3);

    shoot(skeleton);

    assertThat(golem.health()).isCloseTo(20D - FULL_STRIKE * 0.2D, within(1.0E-9D));
  }

  @Test
  void theSameGolemRestsBetweenMobArrows() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);

    assertThat(shoot(skeleton).isCancelled()).isTrue();
    bench.advance(20);
    assertThat(shoot(skeleton).isCancelled()).isFalse();
    bench.advance(21);
    assertThat(shoot(skeleton).isCancelled()).isTrue();
  }

  @Test
  void aSecondGolemCoversWhileTheFirstRests() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    golems.golem(-1.5D, 4.5D);

    assertThat(shoot(skeleton).isCancelled()).isTrue();
    assertThat(shoot(skeleton).isCancelled()).isTrue();
    assertThat(shoot(skeleton).isCancelled()).isFalse();
  }

  @Test
  void sevenGolemsStopAtMostOnePlayerArrowPerTwoSeconds() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    for (int i = 0; i < 6; i++) {
      golems.golem(1.5D + i * 0.25D, 4.5D);
    }
    FakePlayer duelist = new FakePlayer("Duelist", new Loc(bench.world, 0.5D, Y, 8.5D));

    assertThat(shoot(duelist).isCancelled()).isTrue();
    bench.advance(10);
    assertThat(shoot(duelist).isCancelled()).isFalse();
    assertThat(shoot(duelist).isCancelled()).isFalse();
    bench.advance(40);
    assertThat(shoot(duelist).isCancelled()).isTrue();
  }

  @Test
  void aGolemFarFromTheLineStaysOut() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    golem.moveTo(new Loc(bench.world, 7.5D, Y, 4.5D));

    assertThat(shoot(skeleton).isCancelled()).isFalse();
    assertThat(golem.health()).isEqualTo(20D);
  }

  @Test
  void anotherPlayersGolemNeverIntercepts() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    golem.moveTo(new Loc(bench.world, 7.5D, Y, 4.5D));
    RangedMob stranger = bench.world.add(new RangedMob(Id.minecraft("iron_golem"), new Loc(bench.world, 1.5D, Y, 4.5D)));

    assertThat(shoot(skeleton).isCancelled()).isFalse();
    assertThat(stranger.health()).isEqualTo(20D);
  }

  @Test
  void withoutTheMutationTheArrowLands() {
    assertThat(shoot(skeleton).isCancelled()).isFalse();
  }

  @Test
  void aGolemAheadOnTheLineAddsToYourArrows() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    FakeLiving target = MutationKit.zombie(bench.world, 0.5D, Y, 12.5D);
    golem.moveTo(new Loc(bench.world, 1D, Y, 3.5D));

    double covered = archery.hit(archery.loose(), target, 10D).damage();
    bench.kit.learn("ranged", "golemancy", AbilitySlot.SECOND, 3);
    double coveredLater = archery.hit(archery.loose(), target, 10D).damage();

    assertThat(covered).isCloseTo(11.5D, within(1.0E-9D));
    assertThat(coveredLater).isCloseTo(12.5D, within(1.0E-9D));
  }

  @Test
  void noBonusWithoutAGolemBetweenYouAndTheTarget() {
    bench.ability("ranged", "golemancy", AbilitySlot.SECOND, 1);
    FakeLiving target = MutationKit.zombie(bench.world, 0.5D, Y, 12.5D);

    assertThat(archery.hit(archery.loose(), target, 10D).damage()).isEqualTo(10D);
    golem.moveTo(new Loc(bench.world, 0.5D, Y, -3.5D));
    assertThat(archery.hit(archery.loose(), target, 10D).damage()).isEqualTo(10D);
    golem.moveTo(new Loc(bench.world, 6.5D, Y, 3.5D));
    assertThat(archery.hit(archery.loose(), target, 10D).damage()).isEqualTo(10D);
  }

  private FakeProjectile arrowFrom(EntityRef shooter) {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Archery.ARROW, bench.player.location().add(0D, 1D, 2D)));
    arrow.setShooter(shooter);
    arrow.setDamage(ARROW_DAMAGE);
    arrow.setVelocity(TOWARD_PLAYER);
    return arrow;
  }

  private ProjectileHitEvent shoot(EntityRef shooter) {
    return bench.adapt.post(new ProjectileHitEvent(arrowFrom(shooter), bench.player, null, null));
  }
}
