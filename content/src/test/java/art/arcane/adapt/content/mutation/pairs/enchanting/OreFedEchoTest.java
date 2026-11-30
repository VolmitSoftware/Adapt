package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Pickaxe, first ability: Ore Fed Echo charges the off hand book from ore experience. */
class OreFedEchoTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillPickaxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  private static final Id SHARPNESS = Id.minecraft("sharpness");

  @Test
  void oreExperienceChargesTheOffHandBookAtTheFirstLevel() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("enchanting", "pickaxe", AbilitySlot.FIRST, OreFedEcho.class)).isNotNull();
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    mine("diamond_ore", 10, 3);
    assertThat(level()).isEqualTo(1);
    mine("diamond_ore", 10, 1);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void theTopLevelChargesTwiceAsFastAsTheFirst() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    mine("diamond_ore", 10, 2);

    assertThat(level()).isEqualTo(2);
  }

  @Test
  void stoneWithoutExperienceGivesNoCharge() {
    bench.ability("enchanting", "pickaxe", AbilitySlot.FIRST, 3);
    bench.player.inventory().setOffHand(Moves.book("sharpness", 1));

    mine("stone", 10, 10);

    assertThat(level()).isEqualTo(1);
  }

  private void mine(String block, int experience, int times) {
    for (int i = 0; i < times; i++) {
      bench.world.set(0, SignatureBench.Y - 1, 2, block);
      bench.adapt.post(new BlockBreakEvent(bench.player, bench.world.blockAt(0, SignatureBench.Y - 1, 2), true,
          block.equals("stone") ? 0 : experience));
    }
  }

  private int level() {
    return bench.player.inventory().offHand().storedEnchantments().get(SHARPNESS);
  }
}
