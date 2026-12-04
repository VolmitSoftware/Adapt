package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.adaptation.chronos.ChronosStasisField;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos-lead abilities that act inside a field name Stasis Field, which Frozen Moment carries once Chronos is mutated. */
class FieldPairRequirementsTest {
  @TempDir
  Path data;

  static Stream<Arguments> fieldPairs() {
    return Stream.of(
        Arguments.of(SkillPickaxes.class, "pickaxe", AbilitySlot.FIRST, FastHours.class),
        Arguments.of(SkillPickaxes.class, "pickaxe", AbilitySlot.SECOND, StilledFlow.class),
        Arguments.of(SkillTaming.class, "taming", AbilitySlot.SECOND, PackInStasis.class),
        Arguments.of(SkillBlocking.class, "blocking", AbilitySlot.THIRD, ShieldBubble.class),
        Arguments.of(SkillTragOul.class, "tragoul", AbilitySlot.SECOND, FrozenTithe.class),
        Arguments.of(SkillBrewing.class, "brewing", AbilitySlot.SECOND, SteepedBomb.class),
        Arguments.of(SkillSeaborne.class, "seaborne", AbilitySlot.FIRST, StoppedTide.class),
        Arguments.of(SkillKinetics.class, "kinetics", AbilitySlot.THIRD, ShatteredStillness.class),
        Arguments.of(SkillStealth.class, "stealth", AbilitySlot.THIRD, FrozenPrey.class),
        Arguments.of(SkillNether.class, "nether", AbilitySlot.FIRST, HeldFireballs.class),
        Arguments.of(SkillSwords.class, "swords", AbilitySlot.SECOND, HeldBleed.class));
  }

  @ParameterizedTest
  @MethodSource("fieldPairs")
  void aFieldAbilityRequiresStasisField(Class<? extends SimpleSkill<?>> partnerSkill, String partner, AbilitySlot slot,
                                        Class<? extends Signature<?>> type) {
    SignatureBench bench = new SignatureBench(data, List.of(SkillChronos.class, partnerSkill));
    try {
      bench.ability("chronos", partner, slot, 1);

      assertThat(bench.handler("chronos", partner, slot, type).getRequired()).contains(ChronosStasisField.ID);
    } finally {
      bench.close();
    }
  }
}
