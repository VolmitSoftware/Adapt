package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Axes leading Golemancy, third ability: Carpenter's Mend patches your golem when your axe swings at it. */
class CarpentersMendTest {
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
  void aSwingHealsTwentyPercentAndAddsAbsorption() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    AxesMob golem = hurtGolem(4D);

    swing(golem);

    assertThat(golem.health()).isCloseTo(8D, within(0.001D));
    assertThat(golem.absorption()).isEqualTo(6D);
  }

  @Test
  void theTopLevelHealsFortyPercent() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 3);
    AxesMob golem = hurtGolem(4D);

    swing(golem);

    assertThat(golem.health()).isCloseTo(12D, within(0.001D));
  }

  @Test
  void aSecondSwingInsideTheSpacingMendsNothingMore() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    AxesMob golem = hurtGolem(4D);

    swing(golem);
    EntityDamageByEntityEvent again = swing(golem);

    assertThat(golem.health()).isCloseTo(8D, within(0.001D));
    assertThat(again.isCancelled()).isTrue();
  }

  @Test
  void eachGolemKeepsItsOwnSpacing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    AxesMob first = hurtGolem(4D);
    AxesMob second = hurtGolem(4D);

    swing(first);
    swing(second);

    assertThat(first.health()).isCloseTo(8D, within(0.001D));
    assertThat(second.health()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void theSwingNeverHurtsTheGolem() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    AxesMob golem = hurtGolem(10D);

    EntityDamageByEntityEvent hit = swing(golem);

    assertThat(hit.isCancelled()).isTrue();
    assertThat(golem.damageTaken()).isZero();
  }

  @Test
  void aStrangersGolemIsNotMended() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 3.5D, 0.5D);
    stranger.trait(EntityTrait.GOLEM);
    stranger.setHealth(4D);

    EntityDamageByEntityEvent hit = swing(stranger);

    assertThat(stranger.health()).isEqualTo(4D);
    assertThat(hit.isCancelled()).isFalse();
  }

  @Test
  void aSwingWithoutAnAxeMendsNothing() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    axes.bench.player.holding(FakeItem.tool("stick", 0));
    AxesMob golem = hurtGolem(4D);

    swing(golem);

    assertThat(golem.health()).isEqualTo(4D);
  }

  @Test
  void aGolemHitCopiesYourSunderStacksOntoTheTarget() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    AxesMob golem = rig.follower(2.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D);
    AxesKit.addSunder(axes.bench.player, zombie, 2);

    golemHits(golem, zombie);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(3);
  }

  @Test
  void aTargetYouHaveNotSunderedGainsNothingFromAGolemHit() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    AxesMob golem = rig.follower(2.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D);

    golemHits(golem, zombie);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isZero();
  }

  @Test
  void aStrangersGolemHitAddsNoStacks() {
    axes.bench.ability("axes", "golemancy", AbilitySlot.THIRD, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    AxesMob stranger = AxesMob.animal(axes.bench.platform, Id.minecraft("iron_golem"), 2.5D, 0.5D);
    stranger.trait(EntityTrait.GOLEM);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 4D);
    AxesKit.addSunder(axes.bench.player, zombie, 2);

    golemHits(stranger, zombie);

    assertThat(AxesKit.sunderStacks(axes.bench.player, zombie)).isEqualTo(2);
  }

  @Test
  void withoutTheAbilityTheSwingHurtsAsBefore() {
    axes.bench.kit.mutate("axes", "golemancy");
    AxesMob golem = hurtGolem(4D);

    EntityDamageByEntityEvent hit = swing(golem);

    assertThat(golem.health()).isEqualTo(4D);
    assertThat(hit.isCancelled()).isFalse();
  }

  private AxesMob hurtGolem(double health) {
    AxesMob golem = rig.follower(3.5D, 0.5D);
    golem.setHealth(health);
    return golem;
  }

  private EntityDamageByEntityEvent swing(AxesMob golem) {
    return axes.bench.adapt.post(new EntityDamageByEntityEvent(golem, axes.bench.player, axes.bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), 7D, false, FinalDamage.IDENTITY));
  }

  private void golemHits(AxesMob golem, FakeLiving victim) {
    axes.bench.adapt.post(new EntityDamageByEntityEvent(victim, golem, golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 7D,
        false, FinalDamage.IDENTITY));
  }
}
