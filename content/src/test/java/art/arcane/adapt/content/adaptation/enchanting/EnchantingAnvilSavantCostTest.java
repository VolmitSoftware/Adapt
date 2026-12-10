package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.PrepareAnvilEvent;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EnchantingAnvilSavantCostTest {
  @TempDir
  Path data;
  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Smith", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillEnchanting.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void everyLevelTakesAtLeastOneLevelOffASmallJob() {
    for (int level = 1; level <= 4; level++) {
      learn(level);
      for (int cost = 2; cost <= 6; cost++) {
        assertThat(prepare(cost).repairCost()).as("level %d, cost %d", level, cost).isLessThan(cost);
      }
    }
  }

  @Test
  void levelOneTakesASharpnessCombineFromFourToThree() {
    learn(1);

    assertThat(prepare(4).repairCost()).isEqualTo(3);
  }

  @Test
  void largeJobsSaveAtLeastTheAdvertisedPercentage() {
    learn(1);
    StatLines stats = new StatLines();
    savant().addStats(1, stats);
    assertThat(String.join(" ", stats.lines())).contains("17%");

    assertThat(prepare(30).repairCost()).isLessThanOrEqualTo((int) (30 * (1D - 0.1725D)));
    assertThat(prepare(30).repairCost()).isGreaterThanOrEqualTo(24);
  }

  @Test
  void aOneLevelJobStaysAtOne() {
    learn(4);

    assertThat(prepare(1).repairCost()).isEqualTo(1);
  }

  private PrepareAnvilEvent prepare(int cost) {
    ItemRef sword = FakeItem.tool("iron_sword", 250).enchant("sharpness", 3);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("sharpness"), 3);
    return adapt.post(new PrepareAnvilEvent(player, InventoryKind.ANVIL, List.of(sword, book), sword.copy(), "", cost));
  }

  private Adaptation<?> savant() {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("enchanting");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof EnchantingAnvilSavant) {
        return adaptation;
      }
    }
    throw new AssertionError("No anvil savant");
  }

  private void learn(int level) {
    profile.getData().getSkillLine("enchanting").setAdaptation(savant(), level);
  }
}
