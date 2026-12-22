package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemMode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Golemancy, first ability: Iron Echo Slam sends your golems to slam beside a thrown axe's impact. */
class IronEchoSlamTest {
  private static final double IMPACT_Z = 8.5D;

  @TempDir
  Path data;

  private AxesBench axes;
  private AxesGolemRig rig;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillGolemancy.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    for (int x = -6; x <= 8; x++) {
      for (int z = -3; z <= 14; z++) {
        axes.bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    rig = new AxesGolemRig(axes);
  }

  @AfterEach
  void stop() {
    rig.close();
    axes.close();
  }

  @Test
  void followingAndGuardianGolemsLeapAndWorkingGolemsStayOnTheirJob() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 3);
    AxesMob following = rig.golem(1.5D, 0.5D, GolemMode.FOLLOW, GolemCoreType.BLANK);
    AxesMob guarding = rig.golem(2.5D, 0.5D, GolemMode.STAY, GolemCoreType.GUARDIAN);
    AxesMob working = rig.golem(3.5D, 0.5D, GolemMode.WORK, GolemCoreType.LUMBER);
    AxesMob workingGuard = rig.golem(4.5D, 0.5D, GolemMode.WORK, GolemCoreType.GUARDIAN, GolemCoreType.GATHERER);

    strike();

    assertThat(following.velocity().y()).isGreaterThan(0D);
    assertThat(guarding.velocity().y()).isGreaterThan(0D);
    assertThat(working.velocity().y()).isZero();
    assertThat(workingGuard.velocity().y()).isZero();
  }

  @Test
  void theGolemCountGrowsWithTheLevel() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    assertThat(leapingAmongSix()).isEqualTo(2);
  }

  @Test
  void theTopLevelSendsFourGolems() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 3);
    assertThat(leapingAmongSix()).isEqualTo(4);
  }

  @Test
  void aGolemPastTheLevelReachStaysWhereItIs() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    AxesMob far = rig.follower(0.5D, -17D);

    strike();

    assertThat(far.velocity().y()).isZero();
  }

  @Test
  void theSecondLevelReachesTwentyBlocks() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 2);
    AxesMob far = rig.follower(0.5D, -18D);

    strike();

    assertThat(far.velocity().y()).isGreaterThan(0D);
  }

  @Test
  void aSlamDealsItsOwnCenterDamageNotGroundSmash() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    rig.follower(0.5D, 0.5D);
    FakeLiving center = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z);

    strike();
    axes.bench.advance(60);

    assertThat(center.damageTaken()).isCloseTo(6D, within(0.01D));
  }

  @Test
  void aTopLevelSlamHitsHarderAndWiderAndFallsOffToTheEdge() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 3);
    rig.follower(0.5D, 0.5D);
    FakeLiving center = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z);
    FakeLiving edge = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z + 5D);

    strike();
    axes.bench.advance(60);

    assertThat(center.damageTaken()).isCloseTo(10D, within(0.01D));
    assertThat(edge.damageTaken()).isCloseTo(4D + 6D * (1D - 5D / 5D), within(0.01D));
  }

  @Test
  void aLandingInsideAClaimIsRefused() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    AxesMob golem = rig.follower(0.5D, 0.5D);
    FakeLiving victim = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z);
    Protector claim = new Deny(ProtectionCheck.REGION, ProtectionCheck.INTERACT);
    AdaptApi.protection().register(claim);
    try {
      strike();
      axes.bench.advance(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(golem.velocity().y()).isZero();
    assertThat(victim.damageTaken()).isZero();
  }

  @Test
  void everyCreatureASlamHitsTakesTheFullSunderShred() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    rig.follower(0.5D, 0.5D);
    FakeLiving victim = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z);

    strike();
    axes.bench.advance(60);

    assertThat(AxesKit.sunderStacks(axes.bench.player, victim)).isEqualTo(AxesKit.sunderCap(axes.bench.player)).isPositive();
  }

  @Test
  void aSlamSkipsOtherGolemsAndYourOwn() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    AxesMob own = rig.follower(0.5D, 0.5D);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 2D, IMPACT_Z);
    stranger.trait(EntityTrait.GOLEM);

    strike();
    axes.bench.advance(60);

    assertThat(stranger.damageTaken()).isZero();
    assertThat(own.damageTaken()).isZero();
  }

  @Test
  void theSlamHasItsOwnCooldownAndGroundSmashDoesNotSpendIt() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.FIRST, 1);
    IronEchoSlam ability = axes.bench.handler("axes", "golemancy", AbilitySlot.FIRST, IronEchoSlam.class);
    rig.follower(0.5D, 0.5D);

    strike();
    axes.bench.advance(60);

    assertThat(axes.bench.ready(ability)).isFalse();
    FakeLiving second = MutationKit.zombie(axes.bench.world, 2D, SignatureBench.Y, IMPACT_Z);
    strike();
    axes.bench.advance(60);
    assertThat(second.damageTaken()).isZero();
    assertThat(ability.cooldownMillis(1)).isEqualTo(10_000L);
    assertThat(ability.cooldownMillis(2)).isEqualTo(8_000L);
    assertThat(ability.cooldownMillis(3)).isEqualTo(6_000L);
  }

  @Test
  void withoutTheAbilityTheGolemsStayPut() {
    axes.bench.kit.mutate("axes", "golemancy");
    AxesMob golem = rig.follower(0.5D, 0.5D);

    strike();

    assertThat(golem.velocity().y()).isZero();
  }

  private int leapingAmongSix() {
    List<AxesMob> crew = new ArrayList<>();
    for (int i = 0; i < 6; i++) {
      crew.add(rig.follower(0.5D + i, 0.5D));
    }
    strike();
    int leaping = 0;
    for (AxesMob golem : crew) {
      leaping += golem.velocity().y() > 0D ? 1 : 0;
    }
    return leaping;
  }

  /** Lands a thrown axe on the ground at the impact point. */
  private void strike() {
    ProjectileRef ball = axes.thrown("iron_axe");
    ball.teleport(new Loc(axes.bench.world, 0.5D, SignatureBench.Y + 0.5D, IMPACT_Z), null);
    axes.land(ball, axes.bench.world.blockAt(0, SignatureBench.Y - 1, (int) IMPACT_Z));
  }

  /** Refuses the given checks everywhere. */
  private static final class Deny implements Protector {
    private final Set<ProtectionCheck> denied;

    private Deny(ProtectionCheck... denied) {
      this.denied = EnumSet.copyOf(List.of(denied));
    }

    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
      return !denied.contains(check);
    }
  }
}
