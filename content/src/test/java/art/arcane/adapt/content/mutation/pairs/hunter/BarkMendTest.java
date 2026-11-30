package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Axes, second ability: Bark Mend spends a Bark Hide layer for longer regeneration. */
class BarkMendTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "axes", SkillAxes.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHitSpendsALayerForASecondMoreRegeneration() {
    hunter.relearn(AbilitySlot.SECOND, 1);
    int plain = regeneration(0D).durationTicks();

    int mended = regeneration(8D).durationTicks();

    assertThat(mended).isEqualTo(plain + 20);
    assertThat(hunter.bench.player.absorption()).isEqualTo(4D);
  }

  @Test
  void theTopLevelAddsThreeSeconds() {
    hunter.relearn(AbilitySlot.SECOND, 3);
    int plain = regeneration(0D).durationTicks();

    assertThat(regeneration(8D).durationTicks()).isEqualTo(plain + 60);
  }

  @Test
  void withoutTheAbilityBarkIsKept() {
    regeneration(8D);

    assertThat(hunter.bench.player.absorption()).isEqualTo(8D);
  }

  private EffectInstance regeneration(double bark) {
    hunter.bench.player.removeEffect(HunterKit.REGENERATION);
    hunter.bench.player.removeEffect(Id.minecraft("hunger"));
    hunter.bench.player.setModifier(Attributes.MAX_ABSORPTION, new AttributeMod(
        AdaptAttributeService.get().modifierKey(AxeBarkHide.ID.toString(), "bark"), Math.max(4D, bark),
        AttributeOperation.ADD_VALUE));
    hunter.bench.player.setAbsorption(bark);
    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);
    assertThat(hunter.bench.player.hasEffect(HunterKit.REGENERATION)).as("Blood Frenzy regenerates").isTrue();
    return hunter.bench.player.effect(HunterKit.REGENERATION);
  }
}
