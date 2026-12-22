package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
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

class WitheringBiteTest {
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
  void aRankThreeAxeStrikeLaysFiveSecondsOfWitherTwo() {
    bench.ability("axes", "nether", AbilitySlot.FIRST, 3);
    bench.kit.hit(bench.player, victim, 4D, false);

    EffectInstance wither = victim.effect(WitheringBite.WITHER);
    assertThat(wither).isNotNull();
    assertThat(wither.amplifier()).isEqualTo(1);
    assertThat(wither.durationTicks()).isEqualTo(100);
  }

  @Test
  void aSwordHitDoesNotWither() {
    bench.ability("axes", "nether", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    bench.kit.hit(bench.player, victim, 4D, false);

    assertThat(victim.hasEffect(WitheringBite.WITHER)).isFalse();
  }

  @Test
  void refreshingCannotWeakenOrShortenAnExistingCurse() {
    victim.addEffect(EffectInstance.of(WitheringBite.WITHER, 160, 2));
    WitheringBite.wither(victim, 1, 220);
    WitheringBite.wither(victim, 2, 100);

    EffectInstance wither = victim.effect(WitheringBite.WITHER);
    assertThat(wither.amplifier()).isEqualTo(2);
    assertThat(wither.durationTicks()).isEqualTo(160);
    WitheringBite.wither(victim, 2, 200);
    assertThat(victim.effect(WitheringBite.WITHER).durationTicks()).isEqualTo(200);
  }
}
