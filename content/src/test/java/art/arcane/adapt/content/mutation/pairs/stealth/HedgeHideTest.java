package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItemEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Herbalism, first ability: Hedge Hide conceals you in plants. */
class HedgeHideTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void sneakingInGrassVeilsYouFromAMobWatchingPastSixBlocksAtTheFirstLevel() {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "herbalism", AbilitySlot.FIRST, HedgeHide.class)).isNotNull();
    grass();
    PairTests.watcher(bench, 8D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void aMobWatchingFromCloseRangeStillSeesYou() {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, 1);
    grass();
    PairTests.watcher(bench, 5D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isFalse();
  }

  @Test
  void theTopLevelHidesFromThreeBlocks() {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, 3);
    grass();
    PairTests.watcher(bench, 3D);
    bench.player.setSneaking(true);

    PairTests.move(bench, 0D);

    assertThat(PairTests.veiled(bench)).isTrue();
  }

  @Test
  void openGroundOrStandingHidesNothing() {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(true);
    PairTests.move(bench, 0D);
    assertThat(PairTests.veiled(bench)).as("no plants").isFalse();
  }

  @Test
  void eachSownCropUsesOneSeedFromTheDrop() {
    bench.ability("stealth", "herbalism", AbilitySlot.FIRST, 2);
    bench.handler("stealth", "herbalism", AbilitySlot.FIRST, HedgeHide.class).getConfig().pulseMillis = 0L;
    grass();
    for (int x = -2; x <= 2; x++) {
      for (int z = 1; z <= 2; z++) {
        bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("farmland"));
      }
    }
    FakeItemEntity drop = PairTests.drop(bench, "wheat_seeds", 2, 1D);
    bench.player.setSneaking(true);

    for (int pulse = 0; pulse < 3; pulse++) {
      PairTests.move(bench, 0D);
    }

    int planted = 0;
    for (int x = -2; x <= 2; x++) {
      for (int z = 1; z <= 2; z++) {
        if (Id.minecraft("wheat").equals(bench.world.blockAt(x, SignatureBench.Y, z).type())) {
          planted++;
        }
      }
    }
    int left = (drop.isValid() ? drop.item().amount() : 0) + count(Id.minecraft("wheat_seeds"));
    assertThat(planted).isGreaterThanOrEqualTo(1);
    assertThat(planted + left).isEqualTo(2);
  }

  private int count(Id type) {
    int total = 0;
    for (ItemRef item : bench.player.inventory().contents()) {
      if (item != null && type.equals(item.type())) {
        total += item.amount();
      }
    }
    return total;
  }

  private void grass() {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 0), FakeBlockState.of("short_grass"));
  }
}
