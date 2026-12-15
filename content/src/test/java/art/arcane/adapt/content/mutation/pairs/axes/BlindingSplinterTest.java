package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Axes leading Stealth, third ability: Blinding Splinter blinds a mob that just spotted you. */
class BlindingSplinterTest {
  private static final Id BLINDNESS = Id.minecraft("blindness");

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillStealth.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 6.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowAtAMobThatSpottedYouBlindsItAndHidesYou() {
    axes.bench.ability("axes", "stealth", AbilitySlot.THIRD, 1);
    spot();

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(40);
    assertThat(axes.bench.player.hasEffect(Id.minecraft("invisibility"))).isTrue();
  }

  @Test
  void theQuietThrowStillHitsNearbyMobsAndPreservesALongerHide() {
    axes.bench.ability("axes", "stealth", AbilitySlot.THIRD, 2);
    axes.bench.upgrade("axes", Worldsplitter.class, 1);
    Id hidden = Id.minecraft("invisibility");
    FakeLiving nearby = MutationKit.zombie(axes.bench.world, 2.5D, 61D, 6.5D);
    spot();
    var axe = axes.worldsplitterThrow();
    axe.teleport(zombie.location(), null);
    axes.bench.player.addEffect(EffectInstance.of(hidden, 200, 0));
    axes.land(axe, zombie);
    assertThat(zombie.hasEffect(BLINDNESS)).isTrue();
    axes.bench.advance(4);
    assertThat(axes.bench.player.effect(hidden).durationTicks()).isGreaterThan(60);
    assertThat(nearby.damageTaken()).isPositive();
    assertThat(nearby.velocity().x()).isPositive();
  }

  @Test
  void theTopLevelBlindsLonger() {
    axes.bench.ability("axes", "stealth", AbilitySlot.THIRD, 3);
    spot();

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.effect(BLINDNESS).durationTicks()).isEqualTo(80);
  }

  @Test
  void aThrowAtAMobThatNeverSawYouBlindsNothing() {
    axes.bench.ability("axes", "stealth", AbilitySlot.THIRD, 3);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.hasEffect(BLINDNESS)).isFalse();
  }

  private void spot() {
    axes.bench.adapt.post(new EntityTargetEvent(zombie, axes.bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
