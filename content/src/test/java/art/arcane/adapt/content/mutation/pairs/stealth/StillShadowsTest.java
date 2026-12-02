package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Stealth leading Chronos, first ability: Still Shadows slows mobs near you while melded. */
class StillShadowsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void meldedMobsNearYouAreSlowed() {
    bench.ability("stealth", "chronos", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "chronos", AbilitySlot.FIRST, StillShadows.class)).isNotNull();
    PairTests.meld(bench);
    StealthPairMob near = StealthPairMob.at(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    StealthPairMob far = StealthPairMob.at(bench.world, 9.5D, SignatureBench.Y, 0.5D);

    tick();

    assertThat(near.effect(Id.minecraft("slowness")).amplifier()).isZero();
    assertThat(far.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void seenYouSlowNothing() {
    bench.ability("stealth", "chronos", AbilitySlot.FIRST, 3);
    StealthPairMob near = StealthPairMob.at(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bench.player.setSneaking(true);

    tick();

    assertThat(near.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void slowedShareFollowsTheTimeScaleWhereTimeCanBeScaled() {
    assertThat(StillShadows.slowedShare(0, true)).isCloseTo(0.5D, within(1.0E-9D));
    assertThat(StillShadows.slowedShare(1, true)).isCloseTo(2D / 3D, within(1.0E-9D));
    assertThat(StillShadows.slowedShare(2, true)).isCloseTo(0.75D, within(1.0E-9D));
  }

  @Test
  void slowedShareFollowsSlownessElsewhere() {
    assertThat(StillShadows.slowedShare(0, false)).isCloseTo(0.15D, within(1.0E-9D));
    assertThat(StillShadows.slowedShare(2, false)).isCloseTo(0.45D, within(1.0E-9D));
  }

  private void tick() {
    bench.handler("stealth", "chronos", AbilitySlot.FIRST, StillShadows.class).onTick();
    bench.advance(1);
  }
}
