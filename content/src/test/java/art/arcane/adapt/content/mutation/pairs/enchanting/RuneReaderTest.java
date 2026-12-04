package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Enchanting leading Swords, third ability: Rune Reader sees through a duel target's Protection. */
class RuneReaderTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void theFirstLevelIgnoresOneProtectionLevel() {
    bench.ability("enchanting", "swords", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("enchanting", "swords", AbilitySlot.THIRD, RuneReader.class)).isNotNull();
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(Moves.hit(bench, bench.player, armored(), 9.6D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void theTopLevelIgnoresThree() {
    bench.ability("enchanting", "swords", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_sword", 250));

    assertThat(Moves.hit(bench, bench.player, armored(), 8.8D).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void anAxeIgnoresNothing() {
    bench.ability("enchanting", "swords", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("iron_axe", 250));

    assertThat(Moves.hit(bench, bench.player, armored(), 8.8D).damage()).isCloseTo(8.8D, within(1.0E-9D));
  }

  @Test
  void theFloatingTagsNameEachEnchantmentForTheClientLanguage() {
    List<String> drawn = new ArrayList<>();
    AdaptPorts.install(MarkPort.class, new MarkPort() {
      @Override
      public boolean renders(PlayerRef viewer) {
        return true;
      }

      @Override
      public boolean entityText(String channel, String key, PlayerRef viewer, EntityRef entity, List<String> lines,
                                MarkStyle style, int durationTicks) {
        drawn.addAll(lines);
        return true;
      }
    });
    try {
      bench.ability("enchanting", "swords", AbilitySlot.THIRD, 1);
      bench.player.holding(FakeItem.tool("iron_sword", 250));

      Moves.hit(bench, bench.player, armored(), 9.6D);

      assertThat(drawn).containsExactly("<lang:enchantment.minecraft.protection> 4");
    } finally {
      AdaptPorts.uninstall(MarkPort.class);
    }
  }

  private TestMob armored() {
    TestMob zombie = TestMob.spawn(bench.platform, "zombie", 1.5D, 0D);
    zombie.setEquipment(EquipmentSlot.CHEST, FakeItem.tool("iron_chestplate", 240).enchant("protection", 4));
    return zombie;
  }
}
