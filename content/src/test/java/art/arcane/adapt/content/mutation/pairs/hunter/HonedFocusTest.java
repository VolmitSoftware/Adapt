package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.crafting.CraftingMasterwork;
import art.arcane.adapt.content.adaptation.crafting.upgraded.GrandArtisan;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Crafting, third ability: Honed Focus lets a Masterwork weapon ramp past Apex Predator's cap. */
class HonedFocusTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private HonedFocus honed;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "crafting", SkillCrafting.class);
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("hunter", ApexPredator.class, 1);
    hunter.bench.upgrade("crafting", GrandArtisan.class, 1);
    honed = hunter.bench.handler("hunter", "crafting", AbilitySlot.THIRD, HonedFocus.class);
    honed.getConfig().durabilityPerStepByLevel = new int[]{1, 1, 1};
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aMasterworkBladeRampsPastTheCap() {
    double plain = lastOfTwelve(FakeItem.tool("iron_pickaxe", 250));

    assertThat(lastOfTwelve(masterwork())).isGreaterThan(plain);
  }

  @Test
  void aPlainBladeStopsAtTheCap() {
    double first = lastOfTwelve(FakeItem.tool("iron_pickaxe", 250));

    assertThat(lastOfTwelve(FakeItem.tool("iron_pickaxe", 250))).isEqualTo(first);
  }

  private ItemRef masterwork() {
    CraftingMasterwork masterwork = (CraftingMasterwork) hunter.bench.registry.getAdaptation(CraftingMasterwork.ID);
    ItemRef forged = masterwork.reforge(hunter.bench.player, FakeItem.tool(Id.minecraft("iron_pickaxe"), 250),
        CraftingMasterwork.ReforgeLock.NONE, () -> 0.99D);
    assertThat(CraftingMasterwork.bonus(forged)).isNotNull();
    return forged;
  }

  private double lastOfTwelve(ItemRef weapon) {
    hunter.bench.player.holding(weapon);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    double last = 0D;
    for (int hit = 0; hit < 12; hit++) {
      last = hunter.hit(zombie, 2D).damage();
    }
    return last;
  }
}
