package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillEnchanting;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Enchanting leading Herbalism, third ability: Rooted Runes ages crops around an enchanted hoe. */
class RootedRunesTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillEnchanting.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }
  @Test
  void anEnchantedHoeAgesTheCropsAroundYou() throws InterruptedException {
    bench.ability("enchanting", "herbalism", AbilitySlot.THIRD, 3);
    bench.handler("enchanting", "herbalism", AbilitySlot.THIRD, RootedRunes.class).getConfig().radius = 1D;
    field();
    bench.player.holding(FakeItem.tool("iron_hoe", 250).enchant("efficiency", 3).enchant("fortune", 3));

    assertThat(grownWithin(10_000L)).isGreaterThanOrEqualTo(2);
  }

  @Test
  void aPlainHoeAgesNothing() throws InterruptedException {
    bench.ability("enchanting", "herbalism", AbilitySlot.THIRD, 3);
    bench.handler("enchanting", "herbalism", AbilitySlot.THIRD, RootedRunes.class).getConfig().radius = 1D;
    field();
    bench.player.holding(FakeItem.tool("iron_hoe", 250));

    assertThat(grownWithin(4_000L)).isZero();
  }

  private void field() {
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        for (int y = -1; y <= 1; y++) {
          bench.world.set(new BlockPos(x, SignatureBench.Y + y, z), new FakeBlockState(Id.minecraft("wheat"), Map.of("age", "0")));
        }
      }
    }
  }

  private int grownWithin(long millis) throws InterruptedException {
    long until = System.currentTimeMillis() + millis;
    int most = 0;
    while (System.currentTimeMillis() < until) {
      bench.advance(1);
      for (int x = -1; x <= 1; x++) {
        for (int z = -1; z <= 1; z++) {
          for (int y = -1; y <= 1; y++) {
            most = Math.max(most, bench.world.blockAt(x, SignatureBench.Y + y, z).state().age());
          }
        }
      }
      if (most >= 2) {
        return most;
      }
      Thread.sleep(10L);
    }
    return most;
  }
}
