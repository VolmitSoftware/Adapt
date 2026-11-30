package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Loc;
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

/** Axes leading Stealth, first ability: Silent Hatchet lands Assassinate damage on an unaware mob. */
class SilentHatchetTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillStealth.class));
    zombie = MutationKit.zombie(axes.bench.world, 0.5D, 61D, 5.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aThrowIntoAMobFacingAwayLandsPartOfAnAssassination() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 1);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 1.5D * 0.6D, within(1.0E-9D));
  }

  @Test
  void theTopLevelLandsTheWholeStrikeOnAMobThatCannotSeeYou() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 3);
    faceThePlayer();
    zombie.setLineOfSight(false);

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isCloseTo(9D * 1.5D, within(1.0E-9D));
  }

  @Test
  void aMobWatchingYouTakesNoExtra() {
    axes.bench.ability("axes", "stealth", AbilitySlot.FIRST, 3);
    faceThePlayer();

    axes.land(axes.thrown("iron_axe"), zombie);

    assertThat(zombie.damageTaken()).isZero();
  }

  private void faceThePlayer() {
    Loc at = zombie.location();
    zombie.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), 180F, 0F));
  }
}
