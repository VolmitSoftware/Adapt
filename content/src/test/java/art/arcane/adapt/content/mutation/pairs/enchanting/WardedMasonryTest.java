package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Architect, first ability: Warded Masonry wards placed blocks. */
class WardedMasonryTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void blastWardedBricksSurviveAnExplosion() {
    bench.ability("enchanting", "architect", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "architect", AbilitySlot.FIRST, WardedMasonry.class)).isNotNull();
    InventoryClickEvent click = Moves.bookClick(bench, new FakeItem(Id.minecraft("stone_bricks"), 16), Moves.book("blast_protection", 1));

    BlockRef placed = place(click.currentItem());
    BlockRef plain = place(new FakeItem(Id.minecraft("stone_bricks"), 1), 4);
    EntityExplodeEvent boom = bench.adapt.post(new EntityExplodeEvent(TestMob.spawn(bench.platform, "creeper", 3D, 3D),
        placed.location(), new ArrayList<>(List.of(placed, plain)), 1F));

    assertThat(boom.blocks()).containsExactly(plain);
  }

  @Test
  void theTopLevelWardsAWholeStack() {
    bench.ability("enchanting", "architect", AbilitySlot.FIRST, 3);

    InventoryClickEvent click = Moves.bookClick(bench, new FakeItem(Id.minecraft("stone_bricks"), 64), Moves.book("unbreaking", 3));

    assertThat(click.cursor().isEmpty()).isTrue();
  }

  @Test
  void theFirstLevelLeavesBigStacksAlone() {
    bench.ability("enchanting", "architect", AbilitySlot.FIRST, 1);

    InventoryClickEvent click = Moves.bookClick(bench, new FakeItem(Id.minecraft("stone_bricks"), 20), Moves.book("blast_protection", 1));

    assertThat(click.cursor().isEmpty()).isFalse();
  }

  private BlockRef place(ItemRef bricks) {
    return place(bricks, 3);
  }

  private BlockRef place(ItemRef bricks, int x) {
    bench.world.set(x, SignatureBench.Y, 0, "stone_bricks");
    BlockRef block = bench.world.blockAt(x, SignatureBench.Y, 0);
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, block.state(), bench.world.blockAt(x, SignatureBench.Y - 1, 0), bricks, Hand.MAIN_HAND));
    return block;
  }
}
