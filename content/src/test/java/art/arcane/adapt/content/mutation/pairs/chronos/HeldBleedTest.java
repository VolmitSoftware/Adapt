package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.sword.upgraded.Witherblade;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Chronos leading Swords, second ability: Held Bleed holds bleed on pinned mobs and lands it at once. */
class HeldBleedTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void bleedOnAPinnedMobIsHeld() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bleed(zombie).isCancelled()).isTrue();
  }

  @Test
  void theHeldBleedLandsWhenTheFieldEnds() {
    learn(1);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bleed(zombie);
    bleed(zombie);

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(zombie.damageTaken()).isCloseTo(1.15D, within(1.0E-6D));
  }

  @Test
  void theTopLevelLandsItSixtyFivePercentHarder() {
    learn(3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);
    bleed(zombie);
    bleed(zombie);

    bench.advance(StasisBench.FIELD_TICKS + 1);

    assertThat(zombie.damageTaken()).isCloseTo(1.65D, within(1.0E-6D));
  }

  @Test
  void withoutABleedingBladeNothingIsHeld() {
    bench.ability("chronos", "swords", AbilitySlot.SECOND, 3);
    StasisBench.cast(bench, 2.5D, SignatureBench.Y, 0.5D);
    FakeLiving zombie = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 0.5D);

    assertThat(bleed(zombie).isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("chronos", "swords", AbilitySlot.SECOND, level);
    bench.handler("chronos", "swords", AbilitySlot.SECOND, HeldBleed.class);
    bench.upgrade("swords", Witherblade.class, 1);
  }

  private EntityDamageByEntityEvent bleed(FakeLiving target) {
    return StasisBench.hit(bench, target, bench.player, DamageCause.MAGIC, StasisBench.MAGIC, 0.5D);
  }
}
