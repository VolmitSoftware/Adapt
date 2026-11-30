package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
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

/** Chronos leading Brewing, third ability: Learned Antidote shortens a repeated harmful effect. */
class LearnedAntidoteTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id POISON = Id.minecraft("poison");

  @Test
  void aSecondPoisonInAMinuteIsAQuarterShorter() {
    bench.ability("chronos", "brewing", AbilitySlot.THIRD, 1);
    poison();
    bench.player.removeEffect(POISON);

    poison();
    bench.advance(2);

    assertThat(bench.player.effect(POISON).durationTicks()).isEqualTo(150);
  }

  @Test
  void aFirstPoisonRunsItsFullTime() {
    bench.ability("chronos", "brewing", AbilitySlot.THIRD, 3);

    poison();
    bench.advance(2);

    assertThat(bench.player.effect(POISON).durationTicks()).isEqualTo(200);
  }

  private void poison() {
    EffectInstance effect = EffectInstance.of(POISON, 200, 0);
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, POISON, null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
  }
}
