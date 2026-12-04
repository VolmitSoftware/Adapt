package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.mutation.signature.ShadowRiposte;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.mutation.signature.VoidStep;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth-led abilities that only work through a Stealth upgrade name it, so the menus show it as required. */
class StealthPairRequirementsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHunter.class, SkillAxes.class,
        SkillGolemancy.class, SkillSwords.class, SkillBlocking.class, SkillSeaborne.class, SkillChronos.class,
        SkillEnchanting.class, SkillRanged.class, SkillRift.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void abilitiesThatActOnADecoyRequirePhantomDecoy() {
    assertThat(required("hunter", AbilitySlot.SECOND, DecoyInstinct.class)).contains(PhantomDecoy.ID);
    assertThat(required("axes", AbilitySlot.SECOND, ArmedDecoy.class)).contains(PhantomDecoy.ID);
    assertThat(required("golemancy", AbilitySlot.FIRST, GolemDouble.class)).contains(PhantomDecoy.ID);
    assertThat(required("swords", AbilitySlot.SECOND, DecoyBlade.class)).contains(PhantomDecoy.ID);
    assertThat(required("blocking", AbilitySlot.FIRST, ShieldedDecoy.class)).contains(PhantomDecoy.ID);
    assertThat(required("seaborne", AbilitySlot.THIRD, BaitDecoy.class)).contains(PhantomDecoy.ID);
    assertThat(required("chronos", AbilitySlot.SECOND, RetracingDecoy.class)).contains(PhantomDecoy.ID);
    assertThat(required("enchanting", AbilitySlot.SECOND, ThornyDouble.class)).contains(PhantomDecoy.ID);
    assertThat(required("ranged", AbilitySlot.FIRST, DecoyArcher.class)).contains(PhantomDecoy.ID);
    assertThat(required("rift", AbilitySlot.SECOND, PearlDecoy.class)).contains(PhantomDecoy.ID);
    assertThat(required("unarmed", AbilitySlot.SECOND, SwingingDecoy.class)).contains(PhantomDecoy.ID);
  }

  @Test
  void abilitiesThatShadowStepRequirePhantomDecoy() {
    assertThat(required("swords", AbilitySlot.FIRST, ShadowRiposte.class)).contains(PhantomDecoy.ID);
    assertThat(required("rift", AbilitySlot.FIRST, VoidStep.class)).contains(PhantomDecoy.ID);
  }

  @Test
  void feltBeforeRequiresUmbralFormForItsArmorLayer() {
    assertThat(required("chronos", AbilitySlot.THIRD, FeltBefore.class)).contains(UmbralForm.ID);
  }

  private List<Id> required(String partner, AbilitySlot slot, Class<? extends Signature<?>> type) {
    return bench.handler("stealth", partner, slot, type).getRequired();
  }
}
