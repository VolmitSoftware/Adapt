package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockGrowEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Herbalism, second ability: Fortune Seeds carries a Fortune book into the crops. */
class FortuneSeedsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void seededWheatDropsUpToOneMoreAtTheFirstLevel() {
    bench.ability("enchanting", "herbalism", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("enchanting", "herbalism", AbilitySlot.SECOND, FortuneSeeds.class)).isNotNull();

    InventoryClickEvent click = Moves.bookClick(bench, new FakeItem(Id.minecraft("wheat_seeds"), 10), Moves.book("fortune", 3));
    assertThat(click.cursor().isEmpty()).isTrue();

    int harvested = harvest(click.currentItem());
    assertThat(harvested).isBetween(2, 3);
  }

  @Test
  void theTopLevelCarriesFortuneThree() {
    bench.ability("enchanting", "herbalism", AbilitySlot.SECOND, 3);
    ItemRef seeds = Moves.bookClick(bench, new FakeItem(Id.minecraft("wheat_seeds"), 64), Moves.book("fortune", 3)).currentItem();

    int most = 0;
    for (int i = 0; i < 40; i++) {
      most = Math.max(most, harvest(seeds));
    }
    assertThat(most).isBetween(3, 5);
  }

  @Test
  void aStackTooBigForTheLevelKeepsTheBook() {
    bench.ability("enchanting", "herbalism", AbilitySlot.SECOND, 1);

    InventoryClickEvent click = Moves.bookClick(bench, new FakeItem(Id.minecraft("wheat_seeds"), 20), Moves.book("fortune", 3));

    assertThat(click.cursor().isEmpty()).isFalse();
    assertThat(harvest(new FakeItem(Id.minecraft("wheat_seeds"), 20))).isEqualTo(2);
  }

  @Test
  void aMelonGrownBesideASeededStemDropsWithItsFortune() {
    bench.ability("enchanting", "herbalism", AbilitySlot.SECOND, 3);
    ItemRef seeds = Moves.bookClick(bench, new FakeItem(Id.minecraft("melon_seeds"), 10), Moves.book("fortune", 3)).currentItem();

    int most = 0;
    for (int i = 0; i < 40; i++) {
      most = Math.max(most, harvestMelon(seeds));
    }
    assertThat(most).isBetween(4, 6);
  }

  @Test
  void theHarvestKeepsItsFortuneAfterTheBreakClearsTheCropData() {
    bench.ability("enchanting", "herbalism", AbilitySlot.SECOND, 3);
    ItemRef seeds = Moves.bookClick(bench, new FakeItem(Id.minecraft("wheat_seeds"), 64), Moves.book("fortune", 3)).currentItem();

    int most = 0;
    for (int i = 0; i < 40; i++) {
      most = Math.max(most, harvestAfterBreak(seeds));
    }
    assertThat(most).isBetween(3, 5);
  }

  /** The platforms' order: the break settles and drops the block's data, then the drop event follows. */
  private int harvestAfterBreak(ItemRef seeds) {
    bench.world.set(0, SignatureBench.Y, 3, "wheat");
    BlockRef crop = bench.world.blockAt(0, SignatureBench.Y, 3);
    bench.adapt.post(new BlockPlaceEvent(bench.player, crop, crop.state(), bench.world.blockAt(0, SignatureBench.Y - 1, 3), seeds, Hand.MAIN_HAND));
    bench.adapt.post(new BlockBreakEvent(bench.player, crop, true, 0));
    for (Id key : List.copyOf(crop.data().keys())) {
      crop.data().remove(key);
    }
    ItemEntityRef drop = bench.world.createItemEntity(new Vec3(0.5D, SignatureBench.Y, 3.5D), new FakeItem(Id.minecraft("wheat"), 2));
    bench.adapt.post(new BlockDropItemEvent(bench.player, crop, crop.state(), List.of(drop)));
    return drop.item().amount();
  }

  private int harvestMelon(ItemRef seeds) {
    bench.world.set(0, SignatureBench.Y, 3, "melon_stem");
    BlockRef stem = bench.world.blockAt(0, SignatureBench.Y, 3);
    bench.adapt.post(new BlockPlaceEvent(bench.player, stem, stem.state(), bench.world.blockAt(0, SignatureBench.Y - 1, 3), seeds, Hand.MAIN_HAND));
    bench.world.set(1, SignatureBench.Y, 3, "melon");
    BlockRef fruit = bench.world.blockAt(1, SignatureBench.Y, 3);
    bench.adapt.post(new BlockGrowEvent(fruit, fruit.state()));
    ItemEntityRef drop = bench.world.createItemEntity(new Vec3(1.5D, SignatureBench.Y, 3.5D), new FakeItem(Id.minecraft("melon_slice"), 3));
    bench.adapt.post(new BlockDropItemEvent(bench.player, fruit, fruit.state(), List.of(drop)));
    return drop.item().amount();
  }

  private int harvest(ItemRef seeds) {
    bench.world.set(0, SignatureBench.Y, 3, "wheat");
    BlockRef crop = bench.world.blockAt(0, SignatureBench.Y, 3);
    bench.adapt.post(new BlockPlaceEvent(bench.player, crop, crop.state(), bench.world.blockAt(0, SignatureBench.Y - 1, 3), seeds, Hand.MAIN_HAND));
    ItemEntityRef drop = bench.world.createItemEntity(new Vec3(0.5D, SignatureBench.Y, 3.5D), new FakeItem(Id.minecraft("wheat"), 2));
    bench.adapt.post(new BlockDropItemEvent(bench.player, crop, crop.state(), List.of(drop)));
    return drop.item().amount();
  }
}
