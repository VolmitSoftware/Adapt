package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Axes leading Hunter, second ability: Rebound Slam widens a smash landed under Hunter's Heights. */
class ReboundSlamTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillHunter.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aSmashUnderHuntersHeightsReachesAMobPastTheNormalRadius() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving outside = beyondRadius(2D);
    struck();

    axes.smash();

    assertThat(outside.damageTaken()).isPositive();
  }

  @Test
  void theFirstLevelAddsOneBlock() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 1);
    FakeLiving near = beyondRadius(0.5D);
    FakeLiving far = beyondRadius(2.5D);
    struck();

    axes.smash();

    assertThat(near.damageTaken()).isPositive();
    assertThat(far.damageTaken()).isZero();
  }

  @Test
  void withoutHuntersHeightsTheSmashKeepsItsNormalReach() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving inside = beyondRadius(-1D);
    FakeLiving outside = beyondRadius(2D);

    axes.smash();

    assertThat(inside.damageTaken()).isPositive();
    assertThat(outside.damageTaken()).isZero();
  }

  @Test
  void aLeapingPotionIsNotHuntersHeights() {
    axes.bench.ability("axes", "hunter", AbilitySlot.SECOND, 3);
    FakeLiving outside = beyondRadius(2D);
    axes.bench.player.addEffect(EffectInstance.of(Id.minecraft("jump_boost"), 100, 0));

    axes.smash();

    assertThat(outside.damageTaken()).isZero();
  }

  /** A hit puts Hunter's Heights on the player. */
  private void struck() {
    axes.bench.adapt.post(new EntityDamageEvent(axes.bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        1D, FinalDamage.IDENTITY));
  }

  private FakeLiving beyondRadius(double beyond) {
    double radius = SmashLanding.numbers(axes.bench.player).radius();
    return MutationKit.zombie(axes.bench.world, 0.5D + radius + beyond, 61D, 0.5D);
  }
}
