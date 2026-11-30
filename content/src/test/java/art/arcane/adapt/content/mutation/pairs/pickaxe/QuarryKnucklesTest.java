package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Unarmed, first ability: Quarry Knuckles stores fist damage from mined stone. */
class QuarryKnucklesTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillUnarmed.class));
    bench.kit.mutate("pickaxe", "unarmed");
    PickaxeKit.pickaxe(bench);
    zombie = MutationKit.zombie(bench.world, 1.5D, 61D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void minedStoneIsSpentByTheNextPunchUpToTheCap() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.FIRST, 1);
    mineStone(3);
    bench.player.holding(FakeItem.empty());

    double first = bench.kit.hit(bench.player, zombie, 1D, false).damage();
    double second = bench.kit.hit(bench.player, zombie, 1D, false).damage();

    assertThat(first).isEqualTo(3D);
    assertThat(second).isEqualTo(1D);
  }

  @Test
  void aPunchWithoutMinedStoneIsPlain() {
    bench.kit.learn("pickaxe", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.holding(FakeItem.empty());

    assertThat(bench.kit.hit(bench.player, zombie, 1D, false).damage()).isEqualTo(1D);
  }

  private void mineStone(int blocks) {
    for (int block = 0; block < blocks; block++) {
      bench.breakBlock(bench.world.set(block, 58, 3, "stone").blockAt(block, 58, 3));
    }
  }
}
