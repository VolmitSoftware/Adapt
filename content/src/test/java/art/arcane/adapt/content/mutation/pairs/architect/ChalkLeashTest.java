package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.item.ChalkWandItem.Point;
import java.util.List;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Taming, third ability: Chalk Leash reads a chalk circle as a pet yard. */
class ChalkLeashTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aCircleOfGuidePointsHasItsCenterAndRadius() {
    rig.learn(AbilitySlot.THIRD, 1, ChalkLeash.class);
    ChalkLeash.Circle circle = ChalkLeash.circleOf(rig.bench.world, List.of(new Point(-3, 60, 0), new Point(3, 60, 0),
        new Point(0, 60, -3), new Point(0, 60, 3)));

    assertThat(circle.radius()).isEqualTo(3D);
    assertThat(circle.holds(new Loc(rig.bench.world, 1.5D, 60D, 1.5D))).isTrue();
    assertThat(circle.holds(new Loc(rig.bench.world, 6.5D, 60D, 0.5D))).isFalse();
  }

  @Test
  void withoutAGuideNothingHappens() {
    ChalkLeash leash = rig.learn(AbilitySlot.THIRD, 3, ChalkLeash.class);

    leash.onTick();
    rig.bench.advance(2);

    assertThat(rig.bench.player.heardSounds()).isEmpty();
  }

  @Test
  void itNamesChalkLineAsItsRequirement() {
    assertThat(rig.learn(AbilitySlot.THIRD, 1, ChalkLeash.class).getRequired()).containsExactly(ArchitectChalkLine.ID);
  }
}
