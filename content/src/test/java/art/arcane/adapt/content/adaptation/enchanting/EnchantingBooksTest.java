package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingBooksTest {
  private static final Id SILK = Id.minecraft("silk_touch");
  private static final Id FORTUNE = Id.minecraft("fortune");
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id PICKAXE = Id.minecraft("diamond_pickaxe");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private final List<Subscription> rules = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Binder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    adapt.join(player);
    platform.items().conflicting(SILK, FORTUNE).unsupported(SHARPNESS, PICKAXE);
  }

  @AfterEach
  void stop() {
    rules.forEach(Subscription::cancel);
    adapt.close();
  }

  @Test
  void anAllowRuleAdmitsAnEnchantmentVanillaRefusesOnlyForThePlayerMerge() {
    rules.add(EnchantingBooks.allowApply(Id.adapt("test/sharp_picks"), new EnchantingBooks.ApplyRule() {
      @Override
      public boolean allows(PlayerRef who, ItemRef item, Id enchantment) {
        return enchantment.equals(SHARPNESS);
      }
    }));
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561);

    assertThat(EnchantingBooks.merge(pick, Map.of(SHARPNESS, 2)).added()).isEmpty();
    assertThat(EnchantingBooks.merge(player, pick, Map.of(SHARPNESS, 2)).added()).containsEntry(SHARPNESS, 2);
  }

  @Test
  void aConflictRuleLetsSilkTouchJoinFortune() {
    ItemRef pick = FakeItem.tool("diamond_pickaxe", 1561).enchant("fortune", 3);
    assertThat(EnchantingBooks.merge(player, pick, Map.of(SILK, 1)).changed()).isFalse();

    rules.add(EnchantingBooks.allowApply(Id.adapt("test/silk_fortune"), new EnchantingBooks.ApplyRule() {
      @Override
      public boolean ignoresConflict(PlayerRef who, ItemRef item, Id present, Id enchantment) {
        return present.equals(FORTUNE) && enchantment.equals(SILK);
      }
    }));

    EnchantingBooks.Merge merge = EnchantingBooks.merge(player, pick, Map.of(SILK, 1));
    assertThat(merge.merged()).containsEntry(FORTUNE, 3).containsEntry(SILK, 1);
    assertThat(merge.power()).isEqualTo(4);
  }

  @Test
  void aCancelledRuleNoLongerWidensTheCheck() {
    Subscription rule = EnchantingBooks.allowApply(Id.adapt("test/sharp_picks"), new EnchantingBooks.ApplyRule() {
      @Override
      public boolean allows(PlayerRef who, ItemRef item, Id enchantment) {
        return true;
      }
    });
    rule.cancel();

    assertThat(EnchantingBooks.merge(player, FakeItem.tool("diamond_pickaxe", 1561), Map.of(SHARPNESS, 2)).added()).isEmpty();
  }

  @Test
  void conflictsWithAnyChecksBothDirections() {
    assertThat(EnchantingBooks.conflictsWithAny(Set.of(FORTUNE), SILK)).isTrue();
    assertThat(EnchantingBooks.conflictsWithAny(Set.of(SILK), FORTUNE)).isTrue();
    assertThat(EnchantingBooks.conflictsWithAny(Set.of(SHARPNESS), SILK)).isFalse();
  }
}
