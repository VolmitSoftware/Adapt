package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.localization.AdaptLanguage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The lang tables of the Ranged and Excavation abilities carry a name, description, usage and one lore line per stat. */
class ExcavationPairTextTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillExcavation.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void everyAbilityHasItsTextAndAStatLineForEveryLoreLine() {
    bench.ability("ranged", "excavation", AbilitySlot.FIRST, 1);
    for (AbilitySlot slot : AbilitySlot.values()) {
      Signature<?> signature = bench.handler("ranged", "excavation", slot, Signature.class);
      String prefix = PairMessages.signatureKey(signature.getSlot());
      assertThat(AdaptLanguage.builtInCatalog().require(prefix + ".name")).isNotNull();
      assertThat(AdaptLanguage.builtInCatalog().require(prefix + ".description")).isNotNull();
      assertThat(AdaptLanguage.builtInCatalog().require(prefix + ".usage")).isNotNull();
      long lore = AdaptLanguage.builtInCatalog().ids().stream().filter((String id) -> id.startsWith(prefix + ".lore")).count();
      for (int level = 1; level <= signature.getMaxLevel(); level++) {
        StatLines stats = new StatLines();
        signature.addSignatureStats(level, stats);
        assertThat(stats.lines()).as("%s level %d", prefix, level).hasSize((int) lore);
      }
    }
  }
}
