package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Swords, first ability: Blood Ink charges the off hand book from sword kills. */
class BloodInkTest {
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
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void twentyFourSwordKillsRaiseTheBookAtTheFirstLevel() {
    bench.ability("enchanting", "swords", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "swords", AbilitySlot.FIRST, BloodInk.class)).isNotNull();
    arm(FakeItem.tool("iron_sword", 250));

    kill(23);
    assertThat(level()).isEqualTo(1);
    kill(1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsEight() {
    bench.ability("enchanting", "swords", AbilitySlot.FIRST, 3);
    arm(FakeItem.tool("iron_sword", 250));

    kill(8);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void axeKillsChargeNothing() {
    bench.ability("enchanting", "swords", AbilitySlot.FIRST, 3);
    arm(FakeItem.tool("iron_axe", 250));

    kill(30);

    assertThat(level()).isEqualTo(1);
  }

  private void arm(FakeItem weapon) {
    bench.player.holding(weapon);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));
  }

  private void kill(int times) {
    for (int i = 0; i < times; i++) {
      Moves.death(bench, TestMob.spawn(bench.platform, "zombie", 1.5D, 0D), bench.player, 5);
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }
}
