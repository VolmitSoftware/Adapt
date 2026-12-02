package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Axes leading Taming, first ability: Fetch the Hatchet sends a wolf for a thrown axe and marks its target. */
class FetchTheHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillTaming.class));
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aWolfFetchesTheAxeAndHuntsWhatItHit() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    AxesMob cat = AxesMob.pet(axes.bench.platform, axes.bench.player, -4.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(axes.stamped(8D), zombie);

    assertThat(cat.target()).isSameAs(zombie);
    assertThat(wolf.pathedTo()).isNotNull();
    axes.bench.advance(100);
    assertThat(axes.bench.player.inventory().mainHand().type()).isEqualTo(Id.minecraft("iron_axe"));
  }

  @Test
  void theFallbackMarkIsAGlowingEffectThatExpiresByItself() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob.pet(axes.bench.platform, axes.bench.player, 2.5D, 0.5D);
    AxesMob.pet(axes.bench.platform, axes.bench.player, -4.5D, 0.5D);
    FakeLiving zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 8.5D);

    axes.land(axes.stamped(8D), zombie);

    assertThat(zombie.isGlowing()).isFalse();
    assertThat(zombie.effect(Id.minecraft("glowing")).durationTicks()).isEqualTo(80);
  }

  @Test
  void aWolfBeyondTheFirstLevelRangeStaysPut() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 1);
    AxesMob wolf = AxesMob.pet(axes.bench.platform, axes.bench.player, 14.5D, 0.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(wolf.pathedTo()).isNull();
  }

  @Test
  void aStrangersWolfIgnoresTheAxe() {
    axes.bench.ability("axes", "taming", AbilitySlot.FIRST, 3);
    AxesMob wolf = AxesMob.animal(axes.bench.platform, Id.minecraft("wolf"), 2.5D, 0.5D);

    axes.land(axes.stamped(8D), axes.bench.world.blockAt(0, 62, 9));

    assertThat(wolf.pathedTo()).isNull();
  }
}
