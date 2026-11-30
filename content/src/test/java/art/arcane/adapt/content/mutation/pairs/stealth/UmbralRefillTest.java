package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Brewing, third ability: Umbral Refill tops up good potion effects on crouched kills. */
class UmbralRefillTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void aCrouchedKillAddsFiveSecondsUpToThePotionsStart() {
    bench.ability("stealth", "brewing", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "brewing", AbilitySlot.THIRD, UmbralRefill.class)).isNotNull();
    drink(1200);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(500);
  }

  @Test
  void theRefillStopsAtTheStartingTime() {
    bench.ability("stealth", "brewing", AbilitySlot.THIRD, 3);
    drink(1200);
    bench.player.addEffect(EffectInstance.of(SPEED, 1100, 0));
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(1200);
  }

  @Test
  void effectsThatDidNotComeFromAPotionAreLeftAlone() {
    bench.ability("stealth", "brewing", AbilitySlot.THIRD, 3);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    bench.player.setSneaking(true);

    PairTests.kill(bench);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  private void drink(int ticks) {
    bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, SPEED, null, EffectInstance.of(SPEED, ticks, 0),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
  }
}
