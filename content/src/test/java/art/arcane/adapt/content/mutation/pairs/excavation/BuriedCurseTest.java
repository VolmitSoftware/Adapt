package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class BuriedCurseTest {
  private static final Id BINDING = Id.minecraft("binding_curse");
  private static final Id VANISHING = Id.minecraft("vanishing_curse");
  private static final Id PROTECTION = Id.minecraft("protection");

  @TempDir
  Path data;

  private SignatureBench bench;
  private int dug;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillEnchanting.class));
    bench.player.holding(Ground.shovel());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private BuriedCurse learn(int level) {
    Ground.setUp(bench, "enchanting", AbilitySlot.THIRD, level, Map.of());
    return bench.handler("excavation", "enchanting", AbilitySlot.THIRD, BuriedCurse.class);
  }

  private FakeItem cursedHelmet() {
    FakeItem helmet = FakeItem.tool("iron_helmet", 165);
    helmet.setEnchantment(BINDING, 1);
    helmet.setEnchantment(PROTECTION, 3);
    return helmet;
  }

  /** Digs {@code count} grave-soil blocks, each in a fresh spot so none reads as dug and replaced. */
  private void digs(int count, String type) {
    for (int i = 0; i < count; i++) {
      Ground.dig(bench, 2 + (dug % 20), 60, 2 + (dug / 20), type);
      dug++;
    }
  }

  @Test
  void aWornCursedHelmetLosesTheCurseAfterEnoughGraveSoilDigs() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());

    digs(7, "dirt");

    ItemRef helmet = bench.player.inventory().armor(EquipmentSlot.HEAD);
    assertThat(helmet.type()).isEqualTo(Id.minecraft("iron_helmet"));
    assertThat(helmet.enchantmentLevel(BINDING)).isZero();
    assertThat(helmet.enchantmentLevel(PROTECTION)).isEqualTo(3);
  }

  @Test
  void noBurialOrFillingInIsNeeded() {
    learn(1);
    FakeItem tool = FakeItem.tool("iron_pickaxe", 250);
    tool.setEnchantment(VANISHING, 1);
    bench.player.inventory().setItem(4, tool);

    digs(40, "grass_block");

    assertThat(bench.player.inventory().item(4).enchantmentLevel(VANISHING)).isZero();
  }

  @Test
  void oneDigShortOfTheCountLeavesTheCurse() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());

    digs(6, "dirt");

    assertThat(bench.player.inventory().armor(EquipmentSlot.HEAD).enchantmentLevel(BINDING)).isEqualTo(1);
  }

  @Test
  void digsWithNothingCursedDoNotCount() {
    learn(3);
    digs(6, "dirt");
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());

    digs(1, "dirt");

    assertThat(bench.player.inventory().armor(EquipmentSlot.HEAD).enchantmentLevel(BINDING)).isEqualTo(1);
  }

  @Test
  void sandIsNotGraveSoil() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());

    digs(7, "sand");

    assertThat(bench.player.inventory().armor(EquipmentSlot.HEAD).enchantmentLevel(BINDING)).isEqualTo(1);
  }

  @Test
  void placedDirtDoesNotCount() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());
    PlacedBlocks store = PlacedBlocks.install();
    try {
      for (int i = 0; i < 16; i++) {
        BlockRef block = bench.world.set(2 + i, 60, 2, "dirt").blockAt(2 + i, 60, 2);
        XpProvenance.recordPlacement(block, null);
        bench.platform.protection().attemptBreak(bench.player, block);
      }
    } finally {
      store.uninstall();
    }

    assertThat(bench.player.inventory().armor(EquipmentSlot.HEAD).enchantmentLevel(BINDING)).isEqualTo(1);
  }

  @Test
  void wornArmorIsCleansedBeforeTheHotbar() {
    learn(3);
    bench.player.inventory().setArmor(EquipmentSlot.HEAD, cursedHelmet());
    FakeItem tool = FakeItem.tool("iron_pickaxe", 250);
    tool.setEnchantment(VANISHING, 1);
    bench.player.inventory().setItem(4, tool);

    digs(7, "dirt");

    assertThat(bench.player.inventory().armor(EquipmentSlot.HEAD).enchantmentLevel(BINDING)).isZero();
    assertThat(bench.player.inventory().item(4).enchantmentLevel(VANISHING)).isEqualTo(1);
  }

  @Test
  void aCursedBookIsNeverTouched() {
    learn(3);
    FakeItem book = FakeItem.of("enchanted_book");
    book.setStoredEnchantment(BINDING, 1);
    bench.player.inventory().setItem(4, book);

    digs(7, "dirt");

    assertThat(bench.player.inventory().item(4).storedEnchantments()).containsKey(BINDING);
  }
}
