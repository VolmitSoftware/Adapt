package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Trag'oul, first ability: Blooded Pick trades health for durability every few blocks. */
class BloodedPickTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillTragOul.class));
    bench.kit.mutate("pickaxe", "tragoul");
    bench.player.holding(FakeItem.tool("iron_pickaxe", 250).withDamage(100));
    bench.player.setHealth(20D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sixteenBlocksDrinkOneHealthForFourDurability() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.FIRST, 1);

    mine(16);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(96);
    assertThat(bench.player.health()).isEqualTo(19D);
  }

  @Test
  void atHalfHealthThePickaxeDoesNotDrink() {
    bench.kit.learn("pickaxe", "tragoul", AbilitySlot.FIRST, 3);
    bench.player.setHealth(10D);

    mine(16);

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(100);
  }

  private void mine(int blocks) {
    for (int block = 0; block < blocks; block++) {
      bench.breakBlock(bench.world.set(block, 58, 3, "stone").blockAt(block, 58, 3));
    }
  }
}
