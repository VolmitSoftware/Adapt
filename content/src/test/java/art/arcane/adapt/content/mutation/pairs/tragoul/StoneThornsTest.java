package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.content.adaptation.tragoul.TragoulThorns;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** TragOul leading Pickaxe, second ability: Stone Thorns adds Thorns damage per Stone Skin stack. */
class StoneThornsTest {
  @TempDir
  Path data;

  private ThornsHitsBench hits;

  @BeforeEach
  void start() {
    hits = new ThornsHitsBench(data, SkillPickaxes.class, "pickaxe");
  }

  @AfterEach
  void stop() {
    hits.close();
  }


  private static final Id RESISTANCE = Id.minecraft("resistance");

  @Test
  void eachStackAddsThornsDamageUpToTheFirstLevelCap() {
    hits.learn(AbilitySlot.SECOND, 1);
    hits.tide(1);
    hits.bench.upgrade("pickaxe", EternalPick.class, 1);
    hits.bench.player.addEffect(EffectInstance.of(RESISTANCE, 100, 2).withParticles(false));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 2D, within(1.0E-9D));
    assertThat(hits.cued()).isTrue();
  }

  @Test
  void theStackBonusLandsThroughTheHurtCooldownTheReflectionStarted() {
    hits.learn(AbilitySlot.SECOND, 1);
    hits.tide(1);
    hits.bench.upgrade("pickaxe", EternalPick.class, 1);
    hits.bench.player.addEffect(EffectInstance.of(RESISTANCE, 100, 2).withParticles(false));
    FakeLiving attacker = hits.guardedZombie(2.5D);

    hits.struck(attacker, 6D);

    // Crimson Tide's 3 Thorns and 1 drain both land inside the cooldown its Thorns started.
    assertThat(attacker.damageTaken()).isCloseTo(4D + 2D, within(1.0E-9D));
  }

  @Test
  void theTopLevelLetsMoreStacksCount() {
    hits.learn(AbilitySlot.SECOND, 3);
    hits.tide(1);
    hits.bench.upgrade("pickaxe", EternalPick.class, 1);
    hits.bench.player.addEffect(EffectInstance.of(RESISTANCE, 100, 2).withParticles(false));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D + 3D, within(1.0E-9D));
  }

  @Test
  void withoutStoneSkinTheResistanceCountsForNothing() {
    hits.learn(AbilitySlot.SECOND, 3);
    hits.tide(1);
    hits.bench.player.addEffect(EffectInstance.of(RESISTANCE, 100, 2).withParticles(false));
    FakeLiving attacker = hits.zombie(2.5D);

    hits.struck(attacker, 6D);

    assertThat(attacker.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void theStoneCapsShareTheThornsGeometry() {
    hits.learn(AbilitySlot.SECOND, 1);
    hits.tide(1);
    hits.bench.upgrade("pickaxe", EternalPick.class, 1);
    hits.bench.player.addEffect(EffectInstance.of(RESISTANCE, 100, 2).withParticles(false));
    FakeLiving attacker = hits.zombie(2.5D);
    try (TragoulCueSpy spy = new TragoulCueSpy()) {
      hits.struck(attacker, 6D);

      assertThat(spy.named("stone_thorns")).hasSize(1);
      TragoulCueSpy.Sent sent = spy.named("stone_thorns").get(0);
      assertThat(sent.entity()).isSameAs(attacker);
      assertThat(sent.args()).isEqualTo(TragoulThorns.thornArgs(hits.bench.player, attacker, false));
    }
  }
}
