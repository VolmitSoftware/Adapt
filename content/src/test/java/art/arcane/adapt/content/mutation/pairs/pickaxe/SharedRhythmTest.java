package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Excavation, third ability: Shared Rhythm mends the hotbar shovel with each repair. */
class SharedRhythmTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillExcavation.class));
    bench.kit.mutate("pickaxe", "excavation");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", EternalPick.class, 1);
    bench.player.inventory().setItem(1, FakeItem.tool("iron_shovel", 250).withDamage(50));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNaturalOreStrikePaysOutWithoutARepairRoll() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.THIRD, 3);
    PickaxeKit.mine(bench, bench.world.set(2, 58, 2, "diamond_ore").blockAt(2, 58, 2));
    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(18);
  }

  @Test
  void aRepairOfThePickaxeHalfMendsTheShovel() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.THIRD, 1);

    mineWithRepair(4D);

    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(48);
  }

  @Test
  void miningWithoutARepairLeavesTheShovel() {
    bench.kit.learn("pickaxe", "excavation", AbilitySlot.THIRD, 3);

    mineWithRepair(0D);

    assertThat(bench.player.inventory().item(1).damage()).isEqualTo(50);
  }

  private void mineWithRepair(double restored) {
    bench.breakBlock(bench.world.set(2, 58, 2, "stone").blockAt(2, 58, 2));
    AdaptApi.players().find(bench.player).orElseThrow().addStat(PickaxeSignals.REPAIR_RHYTHM_STAT, restored);
    bench.advance(4);
  }
}
