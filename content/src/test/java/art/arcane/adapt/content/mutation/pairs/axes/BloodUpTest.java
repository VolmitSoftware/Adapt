package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.xp.MobOrigin;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.CreatureSpawnEvent;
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

/** Axes leading Hunter, first ability: Blood Up ramps axe damage one stack per landed swing or throw. */
class BloodUpTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void eachLandedSwingAddsAStackThatRaisesTheNextHit() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> cues = axes.cues(AxesDeclarations.CUE_BLOOD_UP);

    double first = swing(zombie);
    double second = swing(zombie);

    assertThat(first).isEqualTo(4D);
    assertThat(second).isCloseTo(4D * 1.06D, within(1.0E-9));
    assertThat(handler().stacks(axes.bench.player)).isEqualTo(2);
    assertThat(cues).hasSize(2);
  }

  @Test
  void aHigherLevelGivesMorePerStack() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 3);

    swing(zombie);
    swing(zombie);

    assertThat(swing(zombie)).isCloseTo(4D * 1.2D, within(1.0E-9));
  }

  @Test
  void oneStackPerSwingRegardlessOfArcTargets() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    axes.bench.upgrade("axes", SunderingCleave.class, 1);
    MutationKit.zombie(axes.bench.world, 1.2D, 61D, 2.8D);
    MutationKit.zombie(axes.bench.world, -0.2D, 61D, 2.8D);

    swing(zombie);

    assertThat(handler().stacks(axes.bench.player)).isEqualTo(1);
  }

  @Test
  void oneStackPerThrowHit() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    ProjectileRef ball = axes.thrown("iron_axe");

    axes.land(ball, zombie);
    axes.land(ball, zombie);
    assertThat(handler().stacks(axes.bench.player)).isEqualTo(1);

    axes.land(axes.thrown("iron_axe"), zombie);
    assertThat(handler().stacks(axes.bench.player)).isEqualTo(2);
  }

  @Test
  void theStacksStopAtTheCapAndLapseAfterTheHold() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);

    for (int i = 0; i < 9; i++) {
      swing(zombie);
    }
    assertThat(handler().stacks(axes.bench.player)).isEqualTo(6);

    handler().getConfig().holdMillis = -1L;
    assertThat(handler().stacks(axes.bench.player)).isZero();
    assertThat(swing(zombie)).isEqualTo(4D);
  }

  @Test
  void switchingTargetsKeepsTheStacks() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    FakeLiving other = MutationKit.zombie(axes.bench.world, 3.5D, 61D, 2.5D);

    swing(zombie);
    swing(zombie);
    double switched = swing(other);

    assertThat(switched).isCloseTo(4D * 1.12D, within(1.0E-9));
    assertThat(handler().stacks(axes.bench.player)).isEqualTo(3);
  }

  @Test
  void farmedMobsPetsAndArmorStandsAddNothing() {
    axes.bench.ability("axes", "hunter", AbilitySlot.FIRST, 1);
    MobOrigin.record(zombie, CreatureSpawnEvent.Reason.SPAWNER);
    FakeLiving pet = MutationKit.zombie(axes.bench.world, 2.5D, 61D, 2.5D);
    pet.setTameOwner(axes.bench.player.uuid());
    FakeLiving stand = MutationKit.zombie(axes.bench.world, -1.5D, 61D, 2.5D);
    stand.trait(EntityTrait.ARMOR_STAND);

    swing(zombie);
    swing(pet);
    swing(stand);

    assertThat(handler().stacks(axes.bench.player)).isZero();
  }

  @Test
  void withoutTheAbilityNothingRamps() {
    axes.bench.kit.mutate("axes", "hunter");

    swing(zombie);

    assertThat(swing(zombie)).isEqualTo(4D);
  }

  private double swing(FakeLiving target) {
    double damage = axes.bench.kit.hit(axes.bench.player, target, 4D, false).damage();
    axes.bench.advance(1);
    return damage;
  }

  private BloodUp handler() {
    return axes.bench.handler("axes", "hunter", AbilitySlot.FIRST, BloodUp.class);
  }
}
