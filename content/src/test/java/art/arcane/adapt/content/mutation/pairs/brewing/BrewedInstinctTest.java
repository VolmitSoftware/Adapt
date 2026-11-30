package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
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

/** Brewing leading Hunter, third ability: Brewed Instinct stretches Hunter's on-hit buffs. */
class BrewedInstinctTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHunter.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aRegenerationGivenAsYouAreHitLastsAQuarterLonger() {
    bench.ability("brewing", "hunter", AbilitySlot.THIRD, 1);
    bench.handler("brewing", "hunter", AbilitySlot.THIRD, BrewedInstinct.class);

    hit();
    grant(EffectInstance.of(BrewTestKit.REGENERATION, 100, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.REGENERATION).durationTicks()).isEqualTo(125);
  }

  @Test
  void theTopLevelStretchesSixtyPercent() {
    bench.ability("brewing", "hunter", AbilitySlot.THIRD, 3);

    hit();
    grant(EffectInstance.of(BrewTestKit.SPEED, 100, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(160);
  }

  @Test
  void aBuffWithoutAHitIsLeftAlone() {
    bench.ability("brewing", "hunter", AbilitySlot.THIRD, 3);

    grant(EffectInstance.of(BrewTestKit.SPEED, 100, 0));
    bench.advance(2);

    assertThat(bench.player.effect(BrewTestKit.SPEED).durationTicks()).isEqualTo(100);
  }

  private void hit() {
    bench.adapt.post(new EntityDamageEvent(bench.player, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 1D,
        FinalDamage.IDENTITY));
  }

  private void grant(EffectInstance effect) {
    bench.player.addEffect(effect);
    bench.adapt.post(new EntityPotionEffectEvent(bench.player, effect.type(), null, effect,
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.PLUGIN));
  }
}
