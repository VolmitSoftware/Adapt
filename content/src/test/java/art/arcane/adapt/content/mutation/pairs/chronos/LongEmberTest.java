package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.Environment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Nether, third ability: Long Ember lengthens Fire Resistance in the Nether. */
class LongEmberTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");

  @Test
  void fireResistanceInTheNetherLastsLonger() {
    bench.ability("chronos", "nether", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);
    bench.world.environment(Environment.NETHER, 0L);

    resist();
    bench.advance(3);

    int stretched = 1000 + (int) Math.round(1000 * (WatchKit.potionExtension(bench.player) + 0.75D));
    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(stretched);
  }

  @Test
  void fireResistanceInTheOverworldLastsLongerToo() {
    bench.ability("chronos", "nether", AbilitySlot.THIRD, 1);
    WatchBench.learnTimeLord(bench);

    resist();
    bench.advance(3);

    int stretched = 1000 + (int) Math.round(1000 * (WatchKit.potionExtension(bench.player) + 0.75D));
    assertThat(bench.player.effect(FIRE_RESISTANCE).durationTicks()).isEqualTo(stretched);
  }

  private void resist() {
    EffectInstance effect = EffectInstance.of(FIRE_RESISTANCE, 1000, 0);
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, FIRE_RESISTANCE, null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
  }
}
