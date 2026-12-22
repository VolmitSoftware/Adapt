package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Rift, third ability: Steady Rift stretches Rift Resistance. */
class SteadyRiftTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillRift.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void riftResistanceLastsThreeTimesAsLong() {
    bench.ability("brewing", "rift", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "rift", AbilitySlot.THIRD, SteadyRift.class);

    grant(rift(60));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.RESISTANCE).durationTicks()).isEqualTo(180);
  }

  @Test
  void theTopLevelStretchesFourTimesUpToTheCap() {
    bench.ability("brewing", "rift", AbilitySlot.THIRD, 3);

    grant(rift(200));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.RESISTANCE).durationTicks()).isEqualTo(600);
  }

  @Test
  void aShownResistanceIsNotRiftResistance() {
    bench.ability("brewing", "rift", AbilitySlot.THIRD, 3);

    grant(EffectInstance.of(BrewTestKit.RESISTANCE, 60, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.RESISTANCE).durationTicks()).isEqualTo(60);
  }

  private static EffectInstance rift(int ticks) {
    return EffectInstance.of(BrewTestKit.RESISTANCE, ticks, 0).withAmbient(true).withParticles(false).withIcon(false);
  }

  private void grant(EffectInstance effect) {
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, effect.type(), null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
