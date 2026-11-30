package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Brewing, second ability: Parry Tonic doses you with your last drunk potion on a parry. */
class ParryTonicTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "brewing", SkillBrewing.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  private static final Id SPEED = Id.minecraft("speed");

  @Test
  void aParryDosesTheLastDrunkPotionForFourSeconds() {
    shield.ability(AbilitySlot.SECOND, 1, ParryTonic.class);
    drink(1);

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(shield.bench.player.effect(SPEED).durationTicks()).isEqualTo(80);
    assertThat(shield.bench.player.effect(SPEED).amplifier()).isEqualTo(1);
  }

  @Test
  void theTopLevelDosesForEightSeconds() {
    shield.ability(AbilitySlot.SECOND, 3, ParryTonic.class);
    drink(0);

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(shield.bench.player.effect(SPEED).durationTicks()).isEqualTo(160);
  }

  @Test
  void withoutADrunkPotionAParryGivesNothing() {
    shield.ability(AbilitySlot.SECOND, 3, ParryTonic.class);
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(shield.bench.player.hasEffect(SPEED)).isFalse();
  }

  private void drink(int amplifier) {
    shield.bench.platform.host().effect(SPEED, EffectCategory.BENEFICIAL, false);
    shield.bench.adapt.post(new EntityPotionEffectEvent(shield.bench.player, SPEED, null, EffectInstance.of(SPEED, 3600, amplifier),
        EntityPotionEffectEvent.Action.ADDED, EntityPotionEffectEvent.Cause.POTION_DRINK));
  }
}
