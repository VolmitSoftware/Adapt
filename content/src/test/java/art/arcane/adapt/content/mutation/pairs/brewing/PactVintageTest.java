package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBloodPact;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Brewing leading Trag'Oul, third ability: Pact Vintage stretches Blood Pact's effects. */
class PactVintageTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillTragOul.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aBloodPactRegenerationLastsAQuarterLonger() {
    bench.ability("brewing", "tragoul", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "tragoul", AbilitySlot.THIRD, PactVintage.class);
    int ticks = pact().getEffectDurationTicks(1);

    grant(EffectInstance.of(BrewTestKit.REGENERATION, ticks, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION).durationTicks()).isEqualTo((int) Math.round(ticks * 1.25D));
  }

  @Test
  void theTopLevelStretchesSeventyFivePercent() {
    bench.ability("brewing", "tragoul", AbilitySlot.THIRD, 3);
    int ticks = pact().getEffectDurationTicks(1);

    grant(EffectInstance.of(BrewTestKit.RESISTANCE, ticks, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.RESISTANCE).durationTicks()).isEqualTo((int) Math.round(ticks * 1.75D));
  }

  @Test
  void anEffectOfAnotherLengthIsLeftAlone() {
    bench.ability("brewing", "tragoul", AbilitySlot.THIRD, 3);

    grant(EffectInstance.of(BrewTestKit.REGENERATION, 7, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION).durationTicks()).isEqualTo(7);
  }

  private TragoulBloodPact pact() {
    return PairAbility.owned(TragoulBloodPact.ID, TragoulBloodPact.class);
  }

  private void grant(EffectInstance effect) {
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, effect.type(), null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
