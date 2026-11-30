package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Axes, second ability: Mineshaft Bore clears mineshaft wood as it bores. */
class MineshaftBoreTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillAxes.class));
    bench.kit.mutate("pickaxe", "axes");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    bench.player.setSneaking(true);
    bench.world.set(0, 60, 1, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void planksInTheFaceAreClearedIntoTheInventory() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.SECOND, 1);
    bench.world.set(0, 61, 1, "oak_planks");

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.world.blockAt(0, 61, 1).isAir()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("oak_planks"), 1)).isTrue();
  }

  @Test
  void railsWaitForTheSecondLevel() {
    bench.kit.learn("pickaxe", "axes", AbilitySlot.SECOND, 1);
    bench.world.set(0, 61, 1, "rail");

    PickaxeKit.mine(bench, bench.world.blockAt(0, 60, 1));

    assertThat(bench.world.blockAt(0, 61, 1).type()).isEqualTo(Id.minecraft("rail"));
  }
}
