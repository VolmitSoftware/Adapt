package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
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

/** Axes leading Stealth, second ability: Leaf Curtain hides you when you sneak-break leaves. */
class LeafCurtainTest {
  private static final Id INVISIBILITY = Id.minecraft("invisibility");

  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillStealth.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void sneakBreakingLeavesHidesYouFromMobs() {
    axes.bench.ability("axes", "stealth", AbilitySlot.SECOND, 1);
    axes.bench.player.setSneaking(true);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 4.5D, 61D, 0.5D);

    axes.chop(1, 62, 0, "oak_leaves");

    assertThat(axes.bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(80);
    assertThat(target(zombie).isCancelled()).isTrue();
  }

  @Test
  void theTopLevelHidesLonger() {
    axes.bench.ability("axes", "stealth", AbilitySlot.SECOND, 3);
    axes.bench.player.setSneaking(true);

    axes.chop(1, 62, 0, "oak_leaves");

    assertThat(axes.bench.player.effect(INVISIBILITY).durationTicks()).isEqualTo(180);
  }

  @Test
  void breakingLeavesStandingUpHidesNothing() {
    axes.bench.ability("axes", "stealth", AbilitySlot.SECOND, 3);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 4.5D, 61D, 0.5D);

    axes.chop(1, 62, 0, "oak_leaves");

    assertThat(axes.bench.player.hasEffect(INVISIBILITY)).isFalse();
    assertThat(target(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent target(FakeLiving mob) {
    return axes.bench.adapt.post(new EntityTargetEvent(mob, axes.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
