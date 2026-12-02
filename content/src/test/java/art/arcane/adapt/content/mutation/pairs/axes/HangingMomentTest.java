package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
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

/** Axes leading Chronos, first ability: Hanging Moment freezes what a Ground Smash launches. */
class HangingMomentTest {
  private static final DataKey<Byte> HELD = DataKey.adapt("chronos_held_projectile", DataCodecs.BYTE);

  @TempDir
  Path data;

  private AxesBench axes;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillChronos.class));
    axes.bench.player.holding(FakeItem.tool("iron_axe", 250));
    zombie = MutationKit.zombie(axes.bench.world, 1.3D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aLaunchedMobHangsForASecond() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);

    axes.smash();
    axes.bench.advance(6);
    assertThat(zombie.hasGravity()).isFalse();
    axes.bench.advance(20);

    assertThat(zombie.hasGravity()).isTrue();
  }

  @Test
  void aHangingMobIsMarkedSoAnUnloadMidHangGivesItsGravityBack() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);

    axes.smash();
    axes.bench.advance(6);

    assertThat(zombie.hasGravity()).isFalse();
    assertThat(zombie.data().has(HELD)).isTrue();
    axes.bench.advance(20);
    assertThat(zombie.data().has(HELD)).isFalse();
  }

  @Test
  void aMobThatFloatedBeforeKeepsFloatingAfter() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 1);
    zombie.setGravity(false);

    axes.smash();
    axes.bench.advance(6 + 20);

    assertThat(zombie.hasGravity()).isFalse();
  }

  @Test
  void theTopLevelHangsTwoSeconds() {
    axes.bench.ability("axes", "chronos", AbilitySlot.FIRST, 3);

    axes.smash();
    axes.bench.advance(6 + 30);

    assertThat(zombie.hasGravity()).isFalse();
  }

  @Test
  void withoutTheAbilityTheSmashLetsGo() {
    axes.bench.kit.mutate("axes", "chronos");

    axes.smash();
    axes.bench.advance(6);

    assertThat(zombie.hasGravity()).isTrue();
  }
}
