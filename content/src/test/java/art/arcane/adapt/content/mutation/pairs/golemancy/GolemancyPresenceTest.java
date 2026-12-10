package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemWorkSpeed;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeWorld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.when;

class GolemancyPresenceTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;
  private GolemRig rig;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillGolemancy.class));
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    rig = new GolemRig(bench);
  }

  @AfterEach
  void stop() {
    rig.close();
    bench.close();
  }

  @Test
  void golemsNearAMasterworkedOwnerHitAQuarterHarderAndFarOnesDoNot() {
    masterwork();
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);
    GolemRig.Golem far = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 40.5D, 0.5D);

    assertThat(rig.hit(mob(12.5D), near.mob(), 8D).damage()).isCloseTo(10D, within(1.0E-9));
    assertThat(rig.hit(mob(42.5D), far.mob(), 8D).damage()).isCloseTo(8D, within(1.0E-9));
  }

  @Test
  void withoutTheMasterworkGolemsHitAsUsual() {
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);

    assertThat(rig.hit(mob(12.5D), near.mob(), 8D).damage()).isCloseTo(8D, within(1.0E-9));
    assertThat(GolemWorkSpeed.intervalMultiplier(near.handle())).isEqualTo(1D);
  }

  @Test
  void golemsNearAMasterworkedOwnerWorkAQuarterFaster() {
    masterwork();
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.HARVESTER, 10.5D, 0.5D);
    GolemRig.Golem far = rig.golem(GolemBody.IRON, GolemCoreType.HARVESTER, 40.5D, 0.5D);

    assertThat(GolemWorkSpeed.intervalMultiplier(near.handle())).isCloseTo(0.8D, within(1.0E-9));
    assertThat(GolemWorkSpeed.intervalMultiplier(far.handle())).isEqualTo(1D);
  }

  @Test
  void nearGolemsWearTheOwnersBeneficialEffectsNoLongerThanTheOwnerHasThem() {
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);
    GolemRig.Golem far = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 40.5D, 0.5D);
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 1));
    bench.player.addEffect(EffectInstance.of(POISON, 600, 0));
    masterwork();

    bench.advance(21);

    EffectInstance shared = near.mob().effect(SPEED);
    assertThat(shared).isNotNull();
    assertThat(shared.amplifier()).isEqualTo(1);
    assertThat(shared.durationTicks()).isLessThanOrEqualTo(30);
    assertThat(near.mob().effect(POISON)).isNull();
    assertThat(far.mob().effect(SPEED)).isNull();
    assertThat(bench.player.effect(SPEED).durationTicks()).isLessThanOrEqualTo(600).isGreaterThan(500);
  }

  @Test
  void aSharedEffectNeverOutlastsTheOwnersOwn() {
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);
    masterwork();
    bench.advance(15);
    bench.player.addEffect(EffectInstance.of(SPEED, 8, 0));

    bench.advance(6);

    EffectInstance shared = near.mob().effect(SPEED);
    assertThat(shared).isNotNull();
    assertThat(shared.durationTicks()).isLessThanOrEqualTo(bench.player.effect(SPEED).durationTicks());
  }

  @Test
  void anEffectTheOwnerLosesIsNoLongerRenewedOnTheirGolems() {
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 0));
    masterwork();
    bench.advance(21);
    assertThat(near.mob().effect(SPEED)).isNotNull();

    bench.player.removeEffect(SPEED);
    near.mob().removeEffect(SPEED);
    bench.advance(41);

    assertThat(near.mob().effect(SPEED)).isNull();
  }

  @Test
  void aGolemInAnotherWorldOrDormantIsNotPresent() {
    GolemRig.Golem away = rig.golem(GolemBody.IRON, GolemCoreType.HARVESTER, 10.5D, 0.5D);
    GolemRig.Golem dormant = rig.golem(GolemBody.IRON, GolemCoreType.HARVESTER, 12.5D, 0.5D);
    FakeWorld nether = bench.platform.host().world("world_nether", true);
    away.mob().moveTo(new Loc(nether, 10.5D, SignatureBench.Y, 0.5D));
    when(dormant.handle().isDormant()).thenReturn(true);
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 0));
    masterwork();

    bench.advance(21);

    assertThat(GolemWorkSpeed.intervalMultiplier(away.handle())).isEqualTo(1D);
    assertThat(GolemWorkSpeed.intervalMultiplier(dormant.handle())).isEqualTo(1D);
    assertThat(away.mob().effect(SPEED)).isNull();
    assertThat(dormant.mob().effect(SPEED)).isNull();
  }

  @Test
  void undoingTheMasterworkEndsTheBonusesAndTheSharing() {
    GolemRig.Golem near = rig.golem(GolemBody.IRON, GolemCoreType.GUARDIAN, 10.5D, 0.5D);
    bench.player.addEffect(EffectInstance.of(SPEED, 600, 0));
    masterwork();
    bench.advance(21);
    assertThat(near.mob().effect(SPEED)).isNotNull();

    assertThat(SkillMasterworks.unmasterwork(bench.profile.getData(), SkillGolemancy.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);
    near.mob().removeEffect(SPEED);
    bench.advance(41);

    assertThat(near.mob().effect(SPEED)).isNull();
    assertThat(GolemWorkSpeed.intervalMultiplier(near.handle())).isEqualTo(1D);
    assertThat(rig.hit(mob(12.5D), near.mob(), 8D).damage()).isCloseTo(8D, within(1.0E-9));
  }

  private FakeLiving mob(double x) {
    FakeLiving mob = new FakeLiving(Id.minecraft("zombie"), new Loc(bench.world, x, SignatureBench.Y, 0.5D));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    bench.world.add(mob);
    mob.setHealth(20D);
    bench.platform.host().track(mob);
    return mob;
  }

  private void masterwork() {
    PlayerSkillLine line = bench.profile.getData().getSkillLine("golemancy");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(bench.profile.getData(), bench.registry.getSkill("golemancy")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
