package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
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

/** Chronos leading Discovery, third ability: Second Look lights up mobs on a save. */
class SecondLookTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id GLOWING = Id.minecraft("glowing");

  @Test
  void aSaveMakesNearbyMobsGlow() {
    bench.ability("chronos", "discovery", AbilitySlot.THIRD, 1);
    GuardBench.learnGuard(bench);
    FakeLiving attacker = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
    FakeLiving near = MutationKit.zombie(bench.world, 8.5D, SignatureBench.Y, 0.5D);
    FakeLiving far = MutationKit.zombie(bench.world, 30.5D, SignatureBench.Y, 0.5D);

    GuardBench.lethalHit(bench, attacker);
    bench.advance(1);

    assertThat(near.hasEffect(GLOWING)).isTrue();
    assertThat(attacker.hasEffect(GLOWING)).isTrue();
    assertThat(far.hasEffect(GLOWING)).isFalse();
  }

  @Test
  void withoutASaveNothingGlows() {
    bench.ability("chronos", "discovery", AbilitySlot.THIRD, 3);
    FakeLiving attacker = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);

    GuardBench.lethalHit(bench, attacker);
    bench.advance(1);

    assertThat(attacker.hasEffect(GLOWING)).isFalse();
  }
}
