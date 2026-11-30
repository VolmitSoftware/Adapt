package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Enchanting, third ability: Rune Insight lists the enchantments on a creature's gear. */
class RuneInsightTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private DiscoveryMob zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillEnchanting.class));
    zombie = DiscoveryMob.zombie(bench, 0.5D, 4.5D);
    FakeItem helmet = new FakeItem(Id.minecraft("iron_helmet"), 1);
    helmet.setEnchantment(Id.minecraft("protection"), 3);
    zombie.setEquipment(EquipmentSlot.HEAD, helmet);
    FakeItem sword = new FakeItem(Id.minecraft("iron_sword"), 1);
    sword.setEnchantment(Id.minecraft("sharpness"), 2);
    zombie.setEquipment(EquipmentSlot.MAIN_HAND, sword);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstLevelReadsArmorOnly() {
    String runes = RuneInsight.runes(zombie, 1);

    assertThat(runes).contains("Protection").doesNotContain("Sharpness").doesNotContain("III");
  }

  @Test
  void theTopLevelReadsEverythingWithLevels() {
    String runes = RuneInsight.runes(zombie, 3);

    assertThat(runes).contains("Protection").contains("III").contains("Sharpness").contains("II");
  }

  @Test
  void lookingAtTheCreatureShowsTheRunes() {
    bench.ability("discovery", "enchanting", AbilitySlot.THIRD, 2);
    RuneInsight insight = bench.handler("discovery", "enchanting", AbilitySlot.THIRD, RuneInsight.class);

    insight.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }
}
