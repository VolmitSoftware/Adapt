package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.upgraded.HuntersWeb;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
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

/** Ranged leading Brewing, third ability: Lofted Dose stretches harmful effects on a creature Floaters lifts. */
class LoftedDoseTest {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id LEVITATION = Id.minecraft("levitation");

  @TempDir
  Path data;

  private SignatureBench bench;
  private Archery archery;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillBrewing.class));
    archery = new Archery(bench);
    bench.platform.host().effect(POISON, EffectCategory.HARMFUL, false);
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);
    zombie.addEffect(EffectInstance.of(POISON, 100, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aLiftStretchesTheDoseAtTheFirstLevel() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 1);

    liftingHit();

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(125);
  }

  @Test
  void theSameCreatureIsStretchedOncePerWindow() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);
    liftingHit();
    zombie.removeEffect(LEVITATION);

    liftingHit();

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(200);
  }

  @Test
  void aHitThatLiftsNothingStretchesNothing() {
    bench.ability("ranged", "brewing", AbilitySlot.THIRD, 3);

    archery.hit(archery.loose(), zombie, 3D);
    bench.advance(2);

    assertThat(zombie.effect(POISON).durationTicks()).isEqualTo(100);
  }

  private void liftingHit() {
    bench.upgrade("ranged", HuntersWeb.class, 1);
    archery.hit(archery.loose(), zombie, 3D);
    zombie.addEffect(EffectInstance.of(LEVITATION, 40, 0));
    bench.advance(2);
  }
}
