package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Axes leading Golemancy, second ability: Ironbark Bond moves part of every hit you take onto a near golem and heals the crew on axe kills. */
class IronbarkBondTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private AxesGolemRig rig;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillGolemancy.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    rig = new AxesGolemRig(axes);
  }

  @AfterEach
  void stop() {
    rig.close();
    axes.close();
  }

  @Test
  void aShareOfTheHitMovesToTheGolemAtHalf() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob golem = rig.follower(3.5D, 0.5D);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isCloseTo(7D, within(0.001D));
    assertThat(golem.damageTaken()).isCloseTo(1.5D, within(0.001D));
  }

  @Test
  void theShareGrowsWithTheLevel() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 3);
    AxesMob golem = rig.follower(3.5D, 0.5D);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isCloseTo(5D, within(0.001D));
    assertThat(golem.damageTaken()).isCloseTo(2.5D, within(0.001D));
  }

  @Test
  void aGolemBelowAQuarterOfItsHealthTakesNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob golem = rig.follower(3.5D, 0.5D);
    golem.setHealth(4D);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(golem.damageTaken()).isZero();
  }

  @Test
  void aWeakNearGolemIsSkippedForTheNextOneUp() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob weak = rig.follower(2.5D, 0.5D);
    weak.setHealth(4D);
    AxesMob strong = rig.follower(6.5D, 0.5D);

    struck(10D);

    assertThat(weak.damageTaken()).isZero();
    assertThat(strong.damageTaken()).isCloseTo(1.5D, within(0.001D));
  }

  @Test
  void onlyTheNearestGolemTakesTheShare() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob near = rig.follower(2.5D, 0.5D);
    AxesMob far = rig.follower(8.5D, 0.5D);

    struck(10D);

    assertThat(near.damageTaken()).isPositive();
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void aGolemPastTwelveBlocksTakesNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob golem = rig.follower(13.5D, 0.5D);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(golem.damageTaken()).isZero();
  }

  @Test
  void aStrangersGolemTakesNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 3.5D, 0.5D);
    stranger.trait(EntityTrait.GOLEM);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(stranger.damageTaken()).isZero();
  }

  @Test
  void anAxeKillHealsEveryGolemWithinSixteenBlocks() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob near = hurtGolem(3.5D, 10D);
    AxesMob far = hurtGolem(15.5D, 10D);
    AxesMob out = hurtGolem(17.5D, 10D);

    axes.kill(MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D));

    assertThat(near.health()).isCloseTo(14D, within(0.001D));
    assertThat(far.health()).isCloseTo(14D, within(0.001D));
    assertThat(out.health()).isEqualTo(10D);
  }

  @Test
  void theHealGrowsWithTheLevel() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 3);
    AxesMob golem = hurtGolem(3.5D, 10D);

    axes.kill(MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D));

    assertThat(golem.health()).isCloseTo(18D, within(0.001D));
  }

  @Test
  void aSpawnerKillHealsNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob golem = hurtGolem(3.5D, 10D);
    FakeLiving farmed = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D);
    MobOrigin.record(farmed, CreatureSpawnEvent.Reason.SPAWNER);

    axes.kill(farmed);

    assertThat(golem.health()).isEqualTo(10D);
  }

  @Test
  void aKillWithoutAnAxeHealsNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    axes.bench.player.holding(FakeItem.tool("stick", 0));
    AxesMob golem = hurtGolem(3.5D, 10D);

    axes.kill(MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D));

    assertThat(golem.health()).isEqualTo(10D);
  }

  @Test
  void aStrangersGolemIsNotHealed() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.SECOND, 1);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 3.5D, 0.5D);
    stranger.trait(EntityTrait.GOLEM);
    stranger.setHealth(10D);

    axes.kill(MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D));

    assertThat(stranger.health()).isEqualTo(10D);
  }

  @Test
  void withoutTheAbilityTheHitLandsInFull() {
    axes.bench.kit.mutate("axes", "golemancy");
    AxesMob golem = rig.follower(3.5D, 0.5D);

    EntityDamageEvent hit = struck(10D);

    assertThat(hit.damage()).isEqualTo(10D);
    assertThat(golem.damageTaken()).isZero();
  }

  private AxesMob hurtGolem(double x, double health) {
    AxesMob golem = rig.follower(x, 0.5D);
    golem.setHealth(health);
    return golem;
  }

  private EntityDamageEvent struck(double damage) {
    return axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), damage,
        FinalDamage.IDENTITY));
  }
}
