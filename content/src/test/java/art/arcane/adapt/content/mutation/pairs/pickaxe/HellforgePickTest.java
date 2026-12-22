package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Nether, third ability: Hellforge Pick forges the Nether's ores into richer drops. */
class HellforgePickTest {
  private static final Id DEBRIS = Id.minecraft("ancient_debris");
  private static final Id SCRAP = Id.minecraft("netherite_scrap");
  private static final Id NUGGET = Id.minecraft("gold_nugget");
  private static final Id INGOT = Id.minecraft("gold_ingot");
  private static final Id QUARTZ = Id.minecraft("quartz");
  private static final int TRIALS = 400;

  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeItem pick;
  private List<ItemEntityRef> landed = List.of();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    pick = PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "nether", Hellwalker.class, 1);
    listen();
  }

  /** Reads the drops once every handler has had its say, before the engine delivers them. */
  private void listen() {
    bench.adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.HIGHEST,
        (BlockDropItemEvent e) -> landed = new ArrayList<>(e.items()));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void debrisDropsScrapInsteadOfTheBlockAndSometimesTwo() {
    learn(1);
    int two = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      List<ItemEntityRef> drops = mine("ancient_debris", DEBRIS, 1);
      assertThat(total(drops, DEBRIS)).isZero();
      int scrap = total(drops, SCRAP);
      assertThat(scrap).isBetween(1, 2);
      two += scrap == 2 ? 1 : 0;
    }

    assertThat(two / (double) TRIALS).isBetween(0.2D, 0.4D);
  }

  @Test
  void theSecondScrapChanceGrowsWithTheLevel() {
    learn(1);
    double first = secondRate();
    learn(2);
    double second = secondRate();
    learn(3);
    double third = secondRate();

    assertThat(second).isGreaterThan(first + 0.1D);
    assertThat(third).isGreaterThan(second + 0.1D);
    assertThat(third).isBetween(0.65D, 0.85D);
  }

  @Test
  void placedDebrisDropsOnlyTheBlock() {
    learn(3);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      BlockRef block = bench.world.set(2, 60, 2, "ancient_debris").blockAt(2, 60, 2);
      XpProvenance.recordPlacement(block, null);

      List<ItemEntityRef> drops = drop(block, DEBRIS, 1);

      assertThat(total(drops, DEBRIS)).isEqualTo(1);
      assertThat(total(drops, SCRAP)).isZero();
    } finally {
      placed.uninstall();
    }
  }

  @Test
  void silkTouchKeepsTheBlockForDebrisGoldAndQuartz() {
    learn(3);
    pick.enchant("silk_touch", 1);

    assertThat(total(mine("ancient_debris", DEBRIS, 1), DEBRIS)).isEqualTo(1);
    assertThat(total(mine("nether_gold_ore", Id.minecraft("nether_gold_ore"), 1), Id.minecraft("nether_gold_ore"))).isEqualTo(1);
    assertThat(total(mine("nether_quartz_ore", Id.minecraft("nether_quartz_ore"), 1), Id.minecraft("nether_quartz_ore"))).isEqualTo(1);
  }

  @Test
  void netherGoldOreDropsOneIngotPerFourNuggetsRoundedUp() {
    learn(1);

    assertThat(forgedGold(2)).isEqualTo(1);
    assertThat(forgedGold(4)).isEqualTo(1);
    assertThat(forgedGold(5)).isEqualTo(2);
    assertThat(forgedGold(6)).isEqualTo(2);
    assertThat(forgedGold(9)).isEqualTo(3);
  }

  @Test
  void netherGoldOreLeavesNoNuggets() {
    learn(1);

    List<ItemEntityRef> drops = mine("nether_gold_ore", NUGGET, 6);

    assertThat(total(drops, NUGGET)).isZero();
    assertThat(total(drops, INGOT)).isEqualTo(2);
  }

  @Test
  void quartzMinesAtOneFortuneLevelHigher() {
    learn(1);
    int most = 0;
    int plain = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      int quartz = total(mine("nether_quartz_ore", QUARTZ, 1), QUARTZ);
      assertThat(quartz).isBetween(1, 2);
      most = Math.max(most, quartz);
      plain += quartz == 1 ? 1 : 0;
    }

    assertThat(most).isEqualTo(2);
    assertThat(plain / (double) TRIALS).isBetween(0.5D, 0.8D);
  }

  @Test
  void anEnchantedPickaxeGetsItsOwnFortunePlusOne() {
    learn(1);
    pick.enchant("fortune", 2);
    int most = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      int quartz = total(mine("nether_quartz_ore", QUARTZ, 1), QUARTZ);
      assertThat(quartz).isBetween(1, 4);
      most = Math.max(most, quartz);
    }

    assertThat(most).isGreaterThanOrEqualTo(3);
  }

  @Test
  void withoutTheAbilityTheDropsAreVanilla() {
    List<ItemEntityRef> debris = mine("ancient_debris", DEBRIS, 1);
    List<ItemEntityRef> gold = mine("nether_gold_ore", NUGGET, 6);
    int most = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      most = Math.max(most, total(mine("nether_quartz_ore", QUARTZ, 1), QUARTZ));
    }

    assertThat(total(debris, DEBRIS)).isEqualTo(1);
    assertThat(total(gold, NUGGET)).isEqualTo(6);
    assertThat(most).isEqualTo(1);
  }

  @Test
  void withoutHellwalkerNothingIsForged() {
    bench.close();
    bench = new SignatureBench(data.resolve("second"), List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    pick = PickaxeKit.pickaxe(bench);
    listen();
    bench.kit.learn("pickaxe", "nether", AbilitySlot.THIRD, 3);

    assertThat(total(mine("ancient_debris", DEBRIS, 1), DEBRIS)).isEqualTo(1);
  }

  @Test
  void aBareHandForgesNothing() {
    learn(3);
    bench.player.inventory().setMainHand(FakeItem.empty());

    assertThat(total(mine("ancient_debris", DEBRIS, 1), DEBRIS)).isEqualTo(1);
  }

  @Test
  void theForgeSendsItsCueWithTheBlockAndTheCount() {
    learn(1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_HELLFORGE_PICK);

    mine("nether_gold_ore", NUGGET, 6);

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().id("block", null)).isEqualTo(Id.minecraft("nether_gold_ore"));
    assertThat(cues.getFirst().args().integer("count", 0)).isEqualTo(2);
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.THIRD, level);
  }

  private double secondRate() {
    int two = 0;
    for (int trial = 0; trial < TRIALS; trial++) {
      two += total(mine("ancient_debris", DEBRIS, 1), SCRAP) == 2 ? 1 : 0;
    }
    return two / (double) TRIALS;
  }

  private int forgedGold(int nuggets) {
    return total(mine("nether_gold_ore", NUGGET, nuggets), INGOT);
  }

  /** A fresh natural block of {@code ore} broken with {@code amount} of {@code drop} on the ground. */
  private List<ItemEntityRef> mine(String ore, Id drop, int amount) {
    return drop(bench.world.set(2, 60, 2, ore).blockAt(2, 60, 2), drop, amount);
  }

  private List<ItemEntityRef> drop(BlockRef block, Id drop, int amount) {
    FakeItemEntity dropped = new FakeItemEntity(block.center(), new FakeItem(drop, amount));
    bench.adapt.post(new BlockDropItemEvent(bench.player, block, block.state(),
        new ArrayList<ItemEntityRef>(List.of(dropped))));
    return landed;
  }

  private static int total(List<ItemEntityRef> drops, Id type) {
    int total = 0;
    for (ItemEntityRef entity : drops) {
      ItemRef item = entity.item();
      if (type.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }
}
