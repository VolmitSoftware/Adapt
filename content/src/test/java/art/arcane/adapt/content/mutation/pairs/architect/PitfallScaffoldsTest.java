package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Hunter, first ability: Pitfall Scaffolds drop and hold hostiles. */
class PitfallScaffoldsTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "hunter", SkillHunter.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aHostileOnYourArmedScaffoldDropsAndIsHeld() {
    PitfallScaffolds pitfall = rig.learn(AbilitySlot.FIRST, 1, PitfallScaffolds.class);
    rig.bench.player.setSneaking(true);
    BlockRef scaffold = rig.place(3, SignatureBench.Y, 3, "scaffolding");
    FakeLiving zombie = rig.zombie(3.5D, SignatureBench.Y + 1, 3.5D);

    pitfall.onTick();
    rig.bench.advance(2);

    assertThat(scaffold.isAir()).isTrue();
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isTrue();
    assertThat(rig.bench.count(Id.minecraft("scaffolding"))).isEqualTo(1);
  }

  @Test
  void aScaffoldPlacedStandingIsNotArmed() {
    PitfallScaffolds pitfall = rig.learn(AbilitySlot.FIRST, 3, PitfallScaffolds.class);
    BlockRef scaffold = rig.place(3, SignatureBench.Y, 3, "scaffolding");
    rig.zombie(3.5D, SignatureBench.Y + 1, 3.5D);

    pitfall.onTick();
    rig.bench.advance(2);

    assertThat(scaffold.isAir()).isFalse();
  }

  @Test
  void aScaffoldInLandYouMayNoLongerBreakStaysPut() {
    PitfallScaffolds pitfall = rig.learn(AbilitySlot.FIRST, 1, PitfallScaffolds.class);
    rig.bench.player.setSneaking(true);
    BlockRef scaffold = rig.place(3, SignatureBench.Y, 3, "scaffolding");
    FakeLiving zombie = rig.zombie(3.5D, SignatureBench.Y + 1, 3.5D);
    rig.bench.platform.protection().deny(true);

    pitfall.onTick();
    rig.bench.advance(2);

    assertThat(scaffold.type()).isEqualTo(Id.minecraft("scaffolding"));
    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
    assertThat(rig.bench.count(Id.minecraft("scaffolding"))).isZero();
  }
}
