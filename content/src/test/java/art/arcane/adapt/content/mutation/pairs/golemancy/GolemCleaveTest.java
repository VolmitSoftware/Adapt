package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Golemancy leading Axes, second ability: Golem Cleave leaves Sunder, sweeps a cone and launches on the third punch. */
class GolemCleaveTest extends GolemAbilityTest {
  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillAxes.class;
  }

  @Override
  String partner() {
    return "axes";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.SECOND;
  }

  @Test
  void anIronGolemPunchStripsArmorWithSunder() {
    learn(1);
    assertThat(handler(GolemCleave.class)).isNotNull();
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 10D);

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
  }

  @Test
  void thePunchSweepsAMobInTheConeAtSixtyPercentWithoutLearningCleave() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);
    FakeLiving behind = mob("zombie", 3.5D, -1.5D);

    rig.hit(zombie, golem.mob(), 10D);

    assertThat(beside.damageTaken()).isEqualTo(6D);
    assertThat(behind.damageTaken()).isZero();
  }

  @Test
  void theConeGrowsToTheWholeBlowAtLevelThree() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);

    rig.hit(zombie, golem.mob(), 10D);

    assertThat(beside.damageTaken()).isEqualTo(10D);
  }

  @Test
  void aBoneGolemPunchesTheSameWay() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.BONE, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 10D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);

    rig.hit(zombie, golem.mob(), 10D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isLessThan(10D);
    assertThat(beside.damageTaken()).isPositive();
  }

  @Test
  void aFrostGolemNeitherSundersNorSweeps() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.FROST, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 10D);
    FakeLiving beside = mob("zombie", 3.9D, 1.8D);

    rig.hit(zombie, golem.mob(), 10D);

    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(10D);
    assertThat(beside.damageTaken()).isZero();
  }

  @Test
  void sunderBuildsToTheLevelCap() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 20D);

    for (int punch = 0; punch < 2; punch++) {
      rig.hit(zombie, golem.mob(), 1D);
    }
    double afterTwo = zombie.attributeValue(Attributes.ARMOR);
    for (int punch = 0; punch < 6; punch++) {
      rig.hit(zombie, golem.mob(), 1D);
    }

    assertThat(afterTwo).isEqualTo(18D);
    assertThat(zombie.attributeValue(Attributes.ARMOR)).isEqualTo(16D);
  }

  @Test
  void aPlayerInTheConeIsLeftAlone() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    bench.player.teleport(new Loc(bench.world, 3.9D, SignatureBench.Y, 1.8D), null);
    double health = bench.player.health();

    rig.hit(zombie, golem.mob(), 10D);

    assertThat(bench.player.health()).isEqualTo(health);
  }

  @Test
  void theThirdPunchOnOneMobLaunchesItAndWidensTheCone() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    FakeLiving flank = mob("zombie", 5.2D, 0.7D);

    rig.hit(zombie, golem.mob(), 10D);
    rig.hit(zombie, golem.mob(), 10D);
    assertThat(zombie.velocity().y()).isZero();
    assertThat(flank.damageTaken()).isZero();
    rig.hit(zombie, golem.mob(), 10D);

    assertThat(zombie.velocity().y()).isEqualTo(0.55D);
    assertThat(flank.damageTaken()).isEqualTo(6D);
  }

  @Test
  void aHeavyBlowOnTheSameMobWaitsForTheWindow() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 10D);
    }
    zombie.setVelocity(new Vec3(0D, 0D, 0D));

    for (int punch = 0; punch < 3; punch++) {
      rig.hit(zombie, golem.mob(), 10D);
    }

    assertThat(zombie.velocity().y()).isZero();
  }

  @Test
  void aHeavyBlowIsFlaggedOnTheSweepCue() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    mob("zombie", 3.9D, 1.8D);
    List<AdaptEffectEvent> cues = watchCues();

    rig.hit(zombie, golem.mob(), 10D);
    rig.hit(zombie, golem.mob(), 10D);
    rig.hit(zombie, golem.mob(), 10D);

    assertThat(named(cues, GolemancyDeclarations.CUE_GOLEM_CLEAVE)).extracting((AdaptEffectEvent cue) -> cue.args().flag("heavy"))
        .containsExactly(false, false, true);
  }

  @Test
  void aSunderedPunchShedsFlakesInsteadOfACrackDecal() {
    learn(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = armoured("zombie", 3.5D, 1.5D, 10D);
    List<AdaptEffectEvent> cues = watchCues();

    rig.hit(zombie, golem.mob(), 5D);

    assertThat(named(cues, GolemancyDeclarations.CUE_GOLEM_SUNDER)).singleElement().satisfies((AdaptEffectEvent sunder) -> {
      assertThat(sunder.args().integer("stacks", 0)).isEqualTo(1);
      assertThat(sunder.args().vector("from", null)).isEqualTo(golem.mob().location().position());
    });
  }

  @Test
  void theSweepIsOneCueCarryingTheGolemYawAndItsContacts() {
    learn(3);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 3.5D, 0.5D);
    FakeLiving zombie = mob("zombie", 3.5D, 1.5D);
    mob("zombie", 3.9D, 1.8D);
    List<AdaptEffectEvent> cues = watchCues();

    rig.hit(zombie, golem.mob(), 8D);

    assertThat(named(cues, GolemancyDeclarations.CUE_GOLEM_CLEAVE)).singleElement().satisfies((AdaptEffectEvent cleave) -> {
      assertThat(cleave.args().number("yaw", Double.NaN)).isEqualTo((double) golem.mob().location().yaw());
      assertThat(cleave.args().vector("t0", null)).isNotNull();
      assertThat(cleave.args().vector("t3", null)).isNull();
    });
  }
}
