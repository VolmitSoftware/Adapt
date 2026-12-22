package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Enchanting, third ability: Vein Experience raises the experience of chained ore. */
class VeinExperienceTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillEnchanting.class));
    bench.kit.mutate("pickaxe", "enchanting");
    PickaxeKit.pickaxe(bench);
    bench.world.set(3, 60, 3, "diamond_ore");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChainedOreDropsHalfAgainAsMuchExperience() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.THIRD, 1);

    assertThat(PickaxeKit.veinBreak(bench, bench.world.blockAt(3, 60, 3), 4).experience()).isEqualTo(6);
  }

  @Test
  void theTopLevelDoublesExperience() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.THIRD, 3);

    assertThat(PickaxeKit.veinBreak(bench, bench.world.blockAt(3, 60, 3), 4).experience()).isEqualTo(8);
  }

  @Test
  void theSwungOreKeepsItsExperience() {
    bench.kit.learn("pickaxe", "enchanting", AbilitySlot.THIRD, 3);

    BlockBreakEvent swung = bench.adapt.post(new BlockBreakEvent(bench.player, bench.world.blockAt(3, 60, 3), true, 4));

    assertThat(swung.experience()).isEqualTo(4);
  }
}
