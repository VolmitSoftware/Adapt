package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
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

class SoulfireThrowTest {
  @TempDir
  Path data;

  private AxesBench axes;
  private SignatureBench bench;
  private FakeLiving victim;

  @BeforeEach
  void start() {
    axes = new AxesBench(data, List.of(SkillAxes.class, SkillNether.class));
    bench = axes.bench;
    bench.player.holding(FakeItem.tool("iron_axe", 250));
    victim = MutationKit.zombie(bench.world, 0.5D, 61D, 2.5D);
  }

  @AfterEach
  void stop() {
    axes.close();
  }

  @Test
  void aLandedThrowGivesItsOwnerCoverUntilTheCircleExpires() {
    SoulfireThrow fire = (SoulfireThrow) bench.ability("axes", "nether", AbilitySlot.SECOND, 1).getSignature();
    axes.land(axes.thrown("iron_axe"), victim);

    SoulfireThrow.Patch patch = fire.patch(bench.player);
    assertThat(patch).isNotNull();
    assertThat(patch.radius()).isEqualTo(3D);
    assertThat(bench.player.hasEffect(Id.minecraft("fire_resistance"))).isTrue();
    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isTrue();
    bench.advance(99);
    assertThat(patch.ended()).isFalse();
    bench.advance(1);
    assertThat(patch.ended()).isTrue();
    assertThat(fire.patch(bench.player)).isNull();
  }

  @Test
  void theThrowerOutsideTheCircleGetsNoBuff() {
    SoulfireThrow fire = (SoulfireThrow) bench.ability("axes", "nether", AbilitySlot.SECOND, 3).getSignature();
    FakeLiving far = MutationKit.zombie(bench.world, 0.5D, 61D, 9.5D);
    axes.land(axes.thrown("iron_axe"), far);

    assertThat(fire.patch(bench.player).radius()).isEqualTo(5D);
    assertThat(bench.player.hasEffect(Id.minecraft("speed"))).isFalse();
    assertThat(bench.player.hasEffect(Id.minecraft("fire_resistance"))).isFalse();
  }
}
