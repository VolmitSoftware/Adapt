package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.platform.event.inventory.EnchantItemEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Enchanting, third ability: Second Thoughts undoes a fresh enchant on a rewind. */
class SecondThoughtsTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillEnchanting.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void aRewindRightAfterEnchantingGivesThePriceBack() {
    bench.ability("chronos", "enchanting", AbilitySlot.THIRD, 1);
    new RecallKitBench(bench).mark();
    ItemRef sword = enchant();
    bench.player.setLevel(10);

    rewind();

    assertThat(bench.player.inventory().mainHand().enchantmentLevel(SHARPNESS)).isZero();
    assertThat(bench.player.level()).isEqualTo(13);
    assertThat(bench.player.inventory().contains(Id.minecraft("lapis_lazuli"), 3)).isTrue();
  }

  @Test
  void anUndoneEnchantKeepsTheOffersSeenBeforeIt() {
    bench.ability("chronos", "enchanting", AbilitySlot.THIRD, 1);
    new RecallKitBench(bench).mark();
    bench.player.setEnchantmentSeed(1234);
    enchant();
    bench.player.setEnchantmentSeed(5678);

    rewind();

    assertThat(bench.player.enchantmentSeed()).isEqualTo(1234);
  }

  @Test
  void withoutARewindTheEnchantStays() {
    bench.ability("chronos", "enchanting", AbilitySlot.THIRD, 3);
    new RecallKitBench(bench).mark();
    enchant();
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerTeleportEvent(bench.player,
        bench.player.location(), bench.player.location(), art.arcane.adapt.platform.entity.TeleportCause.PLUGIN));

    assertThat(bench.player.inventory().mainHand().enchantmentLevel(SHARPNESS)).isEqualTo(3);
  }

  private ItemRef enchant() {
    ItemRef sword = FakeItem.tool("iron_sword", 250);
    bench.player.holding(sword);
    bench.world.set(new BlockPos(1, SignatureBench.Y, 0), FakeBlockState.of("enchanting_table"));
    bench.adapt.post(new EnchantItemEvent(bench.player, bench.world.blockAt(1, SignatureBench.Y, 0), sword, 2,
        Map.of(SHARPNESS, 3), 30));
    ItemRef held = bench.player.inventory().mainHand();
    held.setEnchantment(SHARPNESS, 3);
    bench.player.inventory().setMainHand(held);
    return held;
  }

  private void rewind() {
    bench.player.setSneaking(true);
    bench.adapt.post(new art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.advance(12);
  }
}
