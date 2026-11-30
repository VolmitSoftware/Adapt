package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Brewing, second ability: Duelist's Draught holds potion time while the duel lasts. */
class DuelistsDraughtTest {
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id POISON = Id.minecraft("poison");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillSwords.class, SkillBrewing.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBeneficialEffectGetsItsTimeBackWhileTheDuelHolds() {
    bench.ability("swords", "brewing", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("swords", "brewing", AbilitySlot.SECOND, DuelistsDraught.class)).isNotNull();
    DuelBenches.duelist(bench, 1);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, false);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));
    bench.advance(21);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(400);
  }

  @Test
  void harmfulEffectsAndEndedDuelsAreLeftAlone() {
    bench.ability("swords", "brewing", AbilitySlot.SECOND, 3);
    DuelBenches.duelist(bench, 1);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    bench.player.addEffect(EffectInstance.of(POISON, 400, 0));
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);
    bench.kit.hit(bench.player, foe, 4D, false);
    bench.player.addEffect(EffectInstance.of(POISON, 100, 0));
    bench.advance(21);
    assertThat(bench.player.effect(POISON).durationTicks()).isEqualTo(100);

    DuelMob.monster(bench.world, -2.5D, 0.5D);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));
    bench.advance(21);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }

  @Test
  void withoutTheAbilityPotionsRunDown() {
    bench.kit.mutate("swords", "brewing");
    DuelBenches.duelist(bench, 1);
    bench.player.addEffect(EffectInstance.of(SPEED, 400, 0));
    DuelMob foe = DuelMob.monster(bench.world, 2.5D, 0.5D);

    bench.kit.hit(bench.player, foe, 4D, false);
    bench.player.addEffect(EffectInstance.of(SPEED, 100, 0));
    bench.advance(21);

    assertThat(bench.player.effect(SPEED).durationTicks()).isEqualTo(100);
  }
}
