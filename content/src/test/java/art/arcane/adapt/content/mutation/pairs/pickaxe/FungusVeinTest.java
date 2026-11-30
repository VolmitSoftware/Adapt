package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Herbalism, third ability: Fungus Vein fells a whole huge mushroom. */
class FungusVeinTest {
  private static final Id CAP = Id.minecraft("red_mushroom_block");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillHerbalism.class));
    bench.kit.mutate("pickaxe", "herbalism");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.player.setSneaking(true);
    for (int x = 0; x <= 8; x++) {
      bench.world.set(x, 64, 3, "red_mushroom_block");
    }
    bench.world.set(0, 63, 3, "mushroom_stem");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theCapAndStemComeDownIntoTheInventory() {
    bench.kit.learn("pickaxe", "herbalism", AbilitySlot.THIRD, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 64, 3));

    assertThat(bench.world.blockAt(8, 64, 3).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, 63, 3).isAir()).isTrue();
    assertThat(bench.player.inventory().contains(CAP, 8)).isTrue();
  }

  @Test
  void standingMiningTakesOneBlock() {
    bench.kit.learn("pickaxe", "herbalism", AbilitySlot.THIRD, 3);
    bench.player.setSneaking(false);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 64, 3));

    assertThat(bench.world.blockAt(1, 64, 3).type()).isEqualTo(CAP);
  }
}
