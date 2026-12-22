package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.EternalPick;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillCrafting;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Crafting, second ability: Maker Mending mends the off-hand piece with each repair. */
class MakerMendingTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillCrafting.class));
    bench.kit.mutate("pickaxe", "crafting");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", EternalPick.class, 1);
    bench.player.inventory().setOffHand(FakeItem.tool("iron_shovel", 250).withDamage(20));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNaturalOreStrikePaysOutWithoutARepairRoll() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.SECOND, 3);
    PickaxeKit.mine(bench, bench.world.set(2, 58, 2, "diamond_ore").blockAt(2, 58, 2));
    assertThat(bench.player.inventory().offHand().damage()).isZero();
  }

  @Test
  void aRepairMendsTheOffHandTool() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.SECOND, 1);

    mineWithRepair(2D);

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(18);
  }

  @Test
  void miningWithoutARepairLeavesIt() {
    bench.kit.learn("pickaxe", "crafting", AbilitySlot.SECOND, 3);

    mineWithRepair(0D);

    assertThat(bench.player.inventory().offHand().damage()).isEqualTo(20);
  }

  private void mineWithRepair(double restored) {
    bench.breakBlock(bench.world.set(2, 58, 2, "stone").blockAt(2, 58, 2));
    AdaptApi.players().find(bench.player).orElseThrow().addStat(PickaxeSignals.REPAIR_RHYTHM_STAT, restored);
    bench.advance(4);
  }
}
