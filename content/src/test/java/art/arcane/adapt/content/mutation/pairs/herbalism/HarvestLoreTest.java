package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.enchanting.upgraded.Soulforged;
import art.arcane.adapt.engine.data.BlockStorePort;
import art.arcane.adapt.engine.data.OwnedPlacementsTest;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlacements;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Enchanting, first ability: Harvest Lore pays experience for every natural crop a sweep takes. */
class HarvestLoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private int next;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillEnchanting.class));
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    AdaptPorts.install(BlockStorePort.class, new OwnedPlacementsTest.MemoryBlockStore());
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(BlockStorePort.class);
    AdaptPorts.uninstall(WorldDataPort.class);
    FakeBreakWaves.uninstall();
    bench.close();
  }

  private HarvestLore learn(int level) {
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, level);
    bench.upgrade("enchanting", Soulforged.class, 1);
    HerbalismG2Tests.learnReplant(bench);
    return bench.handler("herbalism", "enchanting", AbilitySlot.FIRST, HarvestLore.class);
  }

  @Test
  void aNaturalCropPaysTwoPointsAtTheFirstLevel() {
    learn(1);

    pick(1);

    assertThat(bench.world.experience()).containsExactly(2);
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void aHigherLevelPaysMorePerCrop() {
    HarvestLore lore = learn(3);

    pick(1);

    assertThat(bench.world.experience()).containsExactly(lore.getConfig().pointsPerCropByLevel[2]);
    assertThat(lore.getConfig().pointsPerCropByLevel[2]).isGreaterThan(lore.getConfig().pointsPerCropByLevel[0]);
  }

  @Test
  void aCropRipenedByAdaptStaysUnpaidUntilHarvested() {
    learn(1);
    BlockRef grown = HerbalismG2Tests.crop(bench, 2, 0, 7);
    GrownLedger.markGrown(grown);

    HerbalismG2Tests.click(bench, grown);
    bench.advance(10);

    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void theHourlyCapStopsPayment() {
    HarvestLore lore = learn(1);
    lore.getConfig().hourlyCap = 3;

    pick(3);

    assertThat(bench.world.experience()).containsExactly(2, 1);
  }

  @Test
  void aChargeableBookOnTheHotbarTakesTheExperienceInstead() {
    learn(1);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft("sharpness"), 2);
    bench.player.inventory().setItem(3, book);

    pick(1);

    assertThat(bench.world.experience()).isEmpty();
    ItemRef after = bench.player.inventory().item(3);
    assertThat(after.equals(book)).isFalse();
  }

  @Test
  void cropsTakenWithoutHarvestMoonPayNothing() {
    bench.ability("herbalism", "enchanting", AbilitySlot.FIRST, 3);

    pick(2);

    assertThat(bench.world.experience()).isEmpty();
  }

  private void pick(int crops) {
    for (int i = 0; i < crops; i++) {
      HerbalismG2Tests.click(bench, HerbalismG2Tests.crop(bench, 2 + next, 0, 7));
      next++;
      bench.advance(10);
      bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
    }
  }
}
