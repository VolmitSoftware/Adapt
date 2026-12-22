package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The Stone Skin tier a miner keeps for a while after natural stone mining, shared by the Pickaxes abilities. */
class StoneSkinBankTest {
  private static final Id RESISTANCE = Id.minecraft("resistance");
  private static final long BANK_MILLIS = 10_000L;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillBlocking.class));
    bench.kit.mutate("pickaxe", "blocking");
    PickaxeKit.stoneSkin(bench, 3);
    PickaxeKit.pickaxe(bench);
  }

  @AfterEach
  void stop() {
    StoneSkinBank.forget(bench.player.uuid());
    bench.close();
  }

  @Test
  void miningStoneBanksTheLiveTierAfterTheEffectEnds() {
    StoneSkinBank.record(mine("stone"));
    bench.advance(1);
    bench.player.removeEffect(RESISTANCE);

    assertThat(StoneSkinBank.tier(bench.player, BANK_MILLIS)).isEqualTo(3);
  }

  @Test
  void theBankKeepsTheHighestTierSeen() {
    StoneSkinBank.record(mine("stone"));
    bench.advance(1);
    PickaxeKit.stoneSkin(bench, 1);

    StoneSkinBank.record(mine("deepslate"));
    bench.advance(1);

    assertThat(StoneSkinBank.tier(bench.player, BANK_MILLIS)).isEqualTo(3);
  }

  @Test
  void anOreOrABareHandFillsNothing() {
    StoneSkinBank.record(mine("diamond_ore"));
    bench.player.holding(FakeItem.empty());
    StoneSkinBank.record(mine("stone"));
    bench.advance(1);

    assertThat(StoneSkinBank.tier(bench.player, BANK_MILLIS)).isZero();
  }

  @Test
  void theBankRunsOut() throws InterruptedException {
    StoneSkinBank.record(mine("stone"));
    bench.advance(1);
    Thread.sleep(30L);

    assertThat(StoneSkinBank.tier(bench.player, 10L)).isZero();
  }

  @Test
  void spendingEmptiesTheBank() {
    StoneSkinBank.record(mine("stone"));
    bench.advance(1);

    StoneSkinBank.clear(bench.player);

    assertThat(StoneSkinBank.tier(bench.player, BANK_MILLIS)).isZero();
  }

  private BlockBreakEvent mine(String type) {
    BlockRef block = bench.world.set(0, SignatureBench.Y, 3, type).blockAt(0, SignatureBench.Y, 3);
    return new BlockBreakEvent(bench.player, block, true, 0);
  }
}
