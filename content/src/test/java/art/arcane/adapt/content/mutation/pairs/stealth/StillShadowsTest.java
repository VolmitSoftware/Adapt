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

    PairTests.move(bench, 0D);

    assertThat(near.effect(Id.minecraft("slowness")).amplifier()).isZero();
    assertThat(far.hasEffect(Id.minecraft("slowness"))).isFalse();
  }

  @Test
  void seenYouSlowNothing() {
    bench.ability("stealth", "chronos", AbilitySlot.FIRST, 3);
    StealthPairMob near = StealthPairMob.at(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(near.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
