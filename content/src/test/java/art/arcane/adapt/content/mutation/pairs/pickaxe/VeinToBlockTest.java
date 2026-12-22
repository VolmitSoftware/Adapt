package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Crafting, first ability: Vein to Block compacts a vein's haul into storage blocks. */
class VeinToBlockTest {
  private static final Id INGOT = Id.minecraft("iron_ingot");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillCrafting.class));
    bench.kit.mutate("pickaxe", "crafting");
    PickaxeKit.pickaxe(bench);
    bench.player.inventory().setItem(5, new FakeItem(INGOT, 20));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anOffhandIngotCannotCompleteAnUnpaidBlock() {
    bench.player.inventory().setItem(5, new FakeItem(INGOT, 8));
    bench.player.inventory().setOffHand(new FakeItem(INGOT, 1));

    int made = VeinToBlock.compact(bench.player, INGOT, Id.minecraft("iron_block"), 9);

    assertThat(made).isZero();
    assertThat(bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(bench.player.inventory().item(5).amount()).isEqualTo(8);
    assertThat(bench.player.inventory().offHand().amount()).isOne();
  }

  @Test
  void aVeinCompactsEveryNineIngotsAndPaysExperience() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 1);

    vein(bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), new FakeItem(INGOT, 18));
    bench.advance(4);

    assertThat(bench.count(Id.minecraft("iron_block"))).isEqualTo(2);
    assertThat(bench.count(INGOT)).isEqualTo(20);
    assertThat(bench.world.experience()).contains(6);
  }

  @Test
  void ingotsTheVeinDidNotDropAreNotCompacted() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 3);

    vein(bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), new FakeItem(Id.minecraft("raw_iron"), 1));
    bench.advance(4);

    assertThat(bench.count(INGOT)).isEqualTo(20);
    assertThat(bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void aVeinOfPlacedOreCompactsAndPaysNothing() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 3);
    BlockRef ore = bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(ore, null);

      vein(ore, new FakeItem(INGOT, 20));
      bench.advance(4);
    } finally {
      placed.uninstall();
    }

    assertThat(bench.count(Id.minecraft("iron_block"))).isZero();
    assertThat(bench.world.experience()).isEmpty();
  }

  @Test
  void aRenamedStackIsLeftAlone() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 1);
    FakeItem keepsake = new FakeItem(INGOT, 1);
    keepsake.setDisplayName("Keepsake");
    bench.player.inventory().setItem(1, keepsake);
    bench.player.inventory().setItem(5, new FakeItem(INGOT, 9));

    vein(bench.world.set(2, 60, 2, "iron_ore").blockAt(2, 60, 2), new FakeItem(INGOT, 9));
    bench.advance(4);

    assertThat(bench.count(Id.minecraft("iron_block"))).isEqualTo(1);
    assertThat(bench.player.inventory().item(1)).isNotNull();
    assertThat(bench.player.inventory().item(1).hasDisplayName()).isTrue();
  }

  /** A vein break of {@code ore} whose drop event carries {@code drop}, which the bench delivers to the inventory. */
  private void vein(BlockRef ore, FakeItem drop) {
    BlockStateRef broken = ore.state();
    FakeItemEntity dropped = new FakeItemEntity(ore.center(), drop);
    PickaxeKit.veinBreak(bench, ore, 0);
    bench.adapt.post(new BlockDropItemEvent(bench.player, ore, broken, new ArrayList<>(List.<ItemEntityRef>of(dropped))));
    dropped.remove();
  }

  @Test
  void aStoneVeinCompactsNothing() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.FIRST, 3);

    PickaxeKit.veinBreak(bench, bench.world.set(2, 60, 2, "obsidian").blockAt(2, 60, 2), 0);
    bench.advance(4);

    assertThat(bench.count(INGOT)).isEqualTo(20);
  }
}
