package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Motherlode;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Excavation, second ability: Clay Vein chains through clay and gravel. */
class ClayVeinTest {
  private static final Id CLAY = Id.minecraft("clay");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillExcavation.class));
    bench.kit.mutate("pickaxe", "excavation");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Motherlode.class, 1);
    bench.player.setSneaking(true);
    for (int x = 0; x <= 10; x++) {
      bench.world.set(x, 58, 3, "clay");
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theConnectedClayComesDownIntoTheInventory() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.SECOND, 1);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 3));

    assertThat(bench.world.blockAt(8, 58, 3).isAir()).isTrue();
    assertThat(bench.world.blockAt(9, 58, 3).type()).isEqualTo(CLAY);
    assertThat(bench.player.inventory().contains(CLAY, 8)).isTrue();
  }

  @Test
  void standingMiningChainsNothing() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.SECOND, 3);
    bench.player.setSneaking(false);

    PickaxeKit.mine(bench, bench.world.blockAt(0, 58, 3));

    assertThat(bench.world.blockAt(1, 58, 3).type()).isEqualTo(CLAY);
  }
}
