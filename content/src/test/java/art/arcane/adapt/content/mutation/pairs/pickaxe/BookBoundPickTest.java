package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;

import java.util.ArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Enchanting, first ability: Book Bound Pick lends a carried book's enchantment on ore. */
class BookBoundPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillEnchanting.class));
    bench.kit.mutate("pickaxe", "enchanting");
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSilkTouchBookTurnsTheDropIntoTheOreWhileSneaking() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 1);
    book("silk_touch", 1);
    bench.player.setSneaking(true);

    dig();

    assertThat(bench.count(Id.minecraft("iron_ore"))).isEqualTo(1);
    assertThat(bench.count(Id.minecraft("raw_iron"))).isZero();
  }

  @Test
  void aFortuneBookMultipliesTheDropAtTheTopLevel() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    book("fortune", 3);
    for (int dig = 0; dig < 40; dig++) {
      dig();
    }

    assertThat(bench.count(Id.minecraft("raw_iron"))).isGreaterThan(40);
  }

  @Test
  void withoutABookTheDropIsUntouched() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(true);

    dig();

    assertThat(bench.count(Id.minecraft("raw_iron"))).isEqualTo(1);
  }

  private void book(String enchantment, int level) {
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(Id.minecraft(enchantment), level);
    bench.player.inventory().setItem(20, book);
  }

  private BlockDropItemEvent dig() {
    BlockRef ore = bench.world.set(3, 60, 3, "iron_ore").blockAt(3, 60, 3);
    List<ItemEntityRef> items = new ArrayList<>();
    items.add(bench.world.createItemEntity(ore.center().position(), FakeItem.of("raw_iron")));
    return bench.adapt.post(new BlockDropItemEvent(bench.player, ore, FakeBlockState.of("iron_ore"), items));
  }
}
