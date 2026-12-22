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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantRollsTest {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id SWORD = Id.minecraft("diamond_sword");

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    platform.items().conflicting(SHARPNESS, SMITE).unsupported(LOOTING, SWORD);
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void picksSkipConflictsUnsupportedAndDuplicatesAndRaiseToTheFloor() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("smite", 4);
    List<Map<Id, Integer>> rolls = List.of(Map.of(SHARPNESS, 3), Map.of(LOOTING, 2), Map.of(SMITE, 1),
        Map.of(UNBREAKING, 1), Map.of(KNOCKBACK, 2), Map.of(UNBREAKING, 3));

    Map<Id, Integer> picked = EnchantRolls.pick(sword, sword.enchantments(), 2, 2, rolls);

    assertThat(picked).containsExactlyInAnyOrderEntriesOf(Map.of(UNBREAKING, 2, KNOCKBACK, 2));
  }

  @Test
  void picksStopAtTheCountAndStayWithinTheMaximum() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561);

    Map<Id, Integer> picked = EnchantRolls.pick(sword, Map.of(), 1, 9, List.of(Map.of(UNBREAKING, 1), Map.of(KNOCKBACK, 1)));

    assertThat(picked).containsExactly(Map.entry(UNBREAKING, 5));
  }

  @Test
  void compatibleExtraNeverRepeatsWhatTheItemHolds() {
    ItemRef sword = FakeItem.tool("diamond_sword", 1561).enchant("smite", 4);

    Map<Id, Integer> extra = EnchantRolls.compatibleExtra(sword, sword.enchantments(), 2, 30, 1);

    assertThat(extra).doesNotContainKeys(SMITE, SHARPNESS, LOOTING).hasSizeLessThanOrEqualTo(2);
    assertThat(EnchantRolls.compatibleExtra(sword, Map.of(), 0, 30, 1)).isEmpty();
  }
}
