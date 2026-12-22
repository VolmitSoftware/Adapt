package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Unarmed, third ability: Quiet Recovery pays Second Wind and stretches Invisibility. */
class QuietRecoveryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id INVISIBILITY = Id.minecraft("invisibility");
  private static final Id REGENERATION = Id.minecraft("regeneration");

  @Test
  void aCrouchedBareHandKillRegeneratesAndStretchesInvisibilityAnotherSeventyTicks() {
    int umbral = umbralStretch();
    bench.kit.learn("stealth", "unarmed", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "unarmed", AbilitySlot.THIRD, QuietRecovery.class)).isNotNull();

    assertThat(stretch()).isEqualTo(umbral + 70);
    assertThat(bench.player.hasEffect(REGENERATION)).isTrue();
  }

  @Test
  void theTopLevelStretchesInvisibilityEightSecondsMore() {
    int umbral = umbralStretch();
    bench.kit.learn("stealth", "unarmed", AbilitySlot.THIRD, 3);

    assertThat(stretch()).isEqualTo(umbral + 160);
  }

  @Test
  void aKillWithSomethingInHandPaysNothingExtra() {
    int umbral = umbralStretch();
    bench.kit.learn("stealth", "unarmed", AbilitySlot.THIRD, 3);
    bench.player.holding(bench.platform.host().items().create(Id.minecraft("iron_sword")));

    assertThat(stretch()).isEqualTo(umbral);
    assertThat(bench.player.hasEffect(REGENERATION)).isFalse();
  }

  /** What Umbral Recovery alone stretches, on a mutated player who has not learned the ability. */
  private int umbralStretch() {
    bench.kit.mutate("stealth", "unarmed");
    int stretched = stretch();
    bench.player.removeEffect(REGENERATION);
    return stretched;
  }

  private int stretch() {
    bench.player.setSneaking(true);
    bench.player.removeEffect(INVISIBILITY);
    bench.player.addEffect(EffectInstance.of(INVISIBILITY, 100, 0));
    PairTests.kill(bench);
    bench.advance(1);
    return bench.player.effect(INVISIBILITY).durationTicks() - 100;
  }

  @Test
  void aPaidRecoveryFlicksClothForTheKillerAloneAndRegenerationShowsNoParticles() {
    umbralStretch();
    bench.kit.learn("stealth", "unarmed", AbilitySlot.THIRD, 1);
    List<AdaptEffectEvent> flicks = StealthCueLog.cues(bench, "quiet_recovery");

    stretch();

    assertThat(flicks).singleElement().satisfies((AdaptEffectEvent event) -> {
      assertThat(event.type()).isEqualTo(AdaptEffectEvent.Type.ATTACH);
      assertThat(event.entity()).isSameAs(bench.player);
    });
    assertThat(bench.player.effect(REGENERATION).particles()).isFalse();
  }
}
