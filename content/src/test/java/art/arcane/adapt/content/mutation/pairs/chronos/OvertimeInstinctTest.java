package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Hunter, third ability: Overtime Instinct stretches buffs gained when hit. */
class OvertimeInstinctTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillHunter.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id REGENERATION = Id.minecraft("regeneration");

  @Test
  void regenerationGainedFromAHitIsStretched() {
    bench.ability("chronos", "hunter", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);
    OvertimeInstinct instinct = bench.handler("chronos", "hunter", AbilitySlot.THIRD, OvertimeInstinct.class);
    EntityDamageEvent hit = new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"),
        2D, FinalDamage.IDENTITY);

    instinct.struck(hit);
    regenerate();
    instinct.settled(hit);
    bench.advance(3);

    long once = Math.round(100 * WatchKit.potionExtension(bench.player));
    assertThat(bench.player.effect(REGENERATION).durationTicks()).isEqualTo(100 + (int) (once + Math.round(125D * WatchKit.potionExtension(bench.player))));
  }

  @Test
  void regenerationOutsideAHitGetsOnlyOvertimesOwnStretch() {
    bench.ability("chronos", "hunter", AbilitySlot.THIRD, 3);
    WatchBench.learnTimeLord(bench);

    regenerate();
    bench.advance(3);

    assertThat(bench.player.effect(REGENERATION).durationTicks())
        .isEqualTo(100 + (int) Math.round(100 * WatchKit.potionExtension(bench.player)));
  }

  private void regenerate() {
    EffectInstance effect = EffectInstance.of(REGENERATION, 100, 0);
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, REGENERATION, null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
