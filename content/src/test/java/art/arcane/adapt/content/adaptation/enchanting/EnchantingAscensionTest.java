package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingAscensionTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final List<String> ASCENDABLE = List.of("minecraft:sharpness");

  @TempDir
  Path data;

  private TestAdapt adapt;

  @BeforeEach
  void start() {
    adapt = TestAdapt.start(TestPlatform.builder(data).build(), List.of(SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    EnchantingAscension.unhook();
    EnchantingScripts.unhook();
    adapt.close();
  }

  @Test
  void effectiveLevelReadsTheWrittenLevelAndAnAwakeAscension() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    assertThat(EnchantingAscension.effectiveLevel(sword, SHARPNESS)).isEqualTo(5);

    EnchantingAscension.ascend(sword, SHARPNESS);

    assertThat(EnchantingAscension.effectiveLevel(sword, SHARPNESS)).isEqualTo(6);
    assertThat(EnchantingAscension.effectiveLevel(sword, Id.minecraft("smite"))).isZero();
  }

  @Test
  void candidateSkipsAnEnchantmentWithAScript() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("sharpness", 5);
    EnchantingAscension.markGrown(sword, SHARPNESS);
    assertThat(EnchantingAscension.candidate(sword, ASCENDABLE)).isEqualTo(SHARPNESS);

    EnchantingScripts.add(sword, SHARPNESS, 1, EnchantingArcaneSiphon.ID, 1, null, 0L);

    assertThat(EnchantingAscension.candidate(sword, ASCENDABLE)).isNull();
  }
}
