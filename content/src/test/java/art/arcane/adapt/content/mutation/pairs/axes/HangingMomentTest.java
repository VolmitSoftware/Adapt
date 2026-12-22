package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Chronos, first ability: Hanging Moment launches what a thrown axe's impact catches and holds it at the top. */
class HangingMomentTest {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final double IMPACT_Z = 8.5D;

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void anImpactLaunchesAndHangsTheCreaturesInRadius() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving near = zombie(3D);
    FakeLiving far = zombie(4.6D);

    strike();

    assertThat(near.velocity().y()).isGreaterThan(0.4D);
    assertThat(far.velocity().y()).isZero();
    axes.bench.advance(8);
    assertThat(near.hasGravity()).isFalse();
    assertThat(far.hasGravity()).isTrue();
    axes.bench.advance(30);
    assertThat(near.hasGravity()).isTrue();
  }

  @Test
  void aLevelChangeWidensTheCatchAndLengthensTheHang() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 3);
    FakeLiving wide = zombie(5.5D);

    strike();
    axes.bench.advance(8 + 45);

    assertThat(wide.hasGravity()).isFalse();
    axes.bench.advance(10);
    assertThat(wide.hasGravity()).isTrue();
  }

  @Test
  void theCooldownIsItsOwnAndGroundSmashDoesNotSpendIt() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving first = zombie(3D);
    strike();
    axes.bench.advance(8 + 40);
    FakeLiving second = zombie(3.5D);

    strike();

    assertThat(first.hasGravity()).isTrue();
    assertThat(second.velocity().y()).isZero();
    HangingMoment moment = axes.bench.handler("axes", "chronos", AbilitySlot.FIRST, HangingMoment.class);
    assertThat(moment.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(moment.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void aGroundSmashAloneHangsNothing() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving near = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);

    axes.smash();
    axes.bench.advance(8);

    assertThat(near.hasGravity()).isTrue();
  }

  @Test
  void aPlayerIsSlowedAndNeverHung() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakePlayer rival = axes.bench.world.add(new FakePlayer("Rival", new Loc(axes.bench.world, 0.5D, SignatureBench.Y, IMPACT_Z + 2D)));
    axes.bench.platform.host().track(rival);

    strike();
    axes.bench.advance(8);

    assertThat(rival.effect(SLOWNESS).amplifier()).isEqualTo(1);
    assertThat(rival.hasGravity()).isTrue();
    assertThat(rival.velocity().y()).isZero();
  }

  @Test
  void aWardenAndAClaimedVillagerAreNotLaunched() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving warden = axes.bench.world.add(new FakeLiving(Id.minecraft("warden"), at(2D)));
    FakeLiving villager = axes.bench.world.add(new FakeLiving(Id.minecraft("villager"), at(2.5D)));
    FakeLiving zombie = zombie(3D);

    strike();
    axes.bench.advance(8);

    assertThat(warden.velocity().y()).isZero();
    assertThat(warden.hasGravity()).isTrue();
    assertThat(villager.hasGravity()).isTrue();
    assertThat(zombie.hasGravity()).isFalse();
  }

  @Test
  void aCreatureOverTheHealthCapIsNotLaunched() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving tank = axes.bench.world.add(new FakeLiving(Id.minecraft("zombie"), at(3D)) {
      @Override
      public double maxHealth() {
        return 200D;
      }
    });

    strike();
    axes.bench.advance(8);

    assertThat(tank.hasGravity()).isTrue();
  }

  @Test
  void deathReturnsGravity() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving zombie = zombie(3D);
    strike();
    axes.bench.advance(8);
    assertThat(zombie.hasGravity()).isFalse();

    axes.kill(zombie);

    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void unloadingTheChunkReturnsGravity() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving zombie = zombie(3D);
    strike();
    axes.bench.advance(8);

    axes.bench.adapt.post(new ChunkEntitiesEvent(axes.bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.UNLOAD, List.of(zombie)));

    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void theBonusLandsOnlyOnHangingTargets() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    FakeLiving hung = zombie(3D);
    FakeLiving grounded = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D);
    strike();
    axes.bench.advance(8);

    EntityDamageByEntityEvent onHung = axes.bench.kit.hit(axes.bench.player, hung, 10D, false);
    EntityDamageByEntityEvent onGrounded = axes.bench.kit.hit(axes.bench.player, grounded, 10D, false);

    assertThat(onHung.damage()).isEqualTo(12D);
    assertThat(onGrounded.damage()).isEqualTo(10D);
  }

  @Test
  void withoutTheAbilityAnImpactLaunchesNothing() {
    axes.bench.kit.mutate("axes", "chronos");
    FakeLiving zombie = zombie(3D);

    strike();
    axes.bench.advance(8);

    assertThat(zombie.velocity().y()).isZero();
    assertThat(zombie.hasGravity()).isTrue();
  }

  private Loc at(double offset) {
    return new Loc(axes.bench.world, 0.5D, SignatureBench.Y, IMPACT_Z + offset);
  }

  private FakeLiving zombie(double offset) {
    return MutationKit.zombie(axes.bench.world, 0.5D, SignatureBench.Y, IMPACT_Z + offset);
  }

  /** Lands a thrown axe on the ground at the impact point. */
  private void strike() {
    ProjectileRef ball = axes.thrown("iron_axe");
    ball.teleport(new Loc(axes.bench.world, 0.5D, SignatureBench.Y + 0.5D, IMPACT_Z), null);
    axes.land(ball, axes.bench.world.blockAt(0, SignatureBench.Y - 1, (int) IMPACT_Z));
  }
}
