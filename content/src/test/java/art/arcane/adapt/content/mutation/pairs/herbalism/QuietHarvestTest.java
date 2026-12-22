package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.HarvestMoon;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Stealth, second ability: Quiet Harvest picks crops without breaking your cover. */
class QuietHarvestTest {
  private static final Id WART = Id.minecraft("nether_wart");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillHerbalism.class, SkillStealth.class));
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.tool("iron_hoe", 250));
    bench.player.addEffect(EffectInstance.of(Id.minecraft("invisibility"), 200, 0));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aHiddenHarvestReplantsQuietlyAndKeepsTheClickFromOthers() {
    bench.ability("herbalism", "stealth", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    BlockRef wart = wart(1);

    assertThat(HerbalismG1Fixtures.click(bench, wart).isCancelled()).isTrue();
    assertThat(wart.state().age()).isZero();
    assertThat(bench.player.inventory().contains(WART, 1)).isFalse();
  }

  @Test
  void theFirstLevelStopsAfterEightCrops() {
    bench.ability("herbalism", "stealth", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    int quiet = 0;
    for (int x = 1; x <= 9; x++) {
      bench.player.setCooldown(Id.minecraft("iron_hoe"), 0);
      quiet += HerbalismG1Fixtures.click(bench, wart(x)).isCancelled() ? 1 : 0;
    }

    assertThat(quiet).isEqualTo(8);
  }

  @Test
  void theUmbralVeilOfModdedServersHidesTheHarvest() {
    bench.ability("herbalism", "stealth", AbilitySlot.SECOND, 1);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.removeEffect(Id.minecraft("invisibility"));
    bench.player.addEffect(EffectInstance.of(AdaptIds.Effects.VEIL, 200, 0));

    assertThat(HerbalismG1Fixtures.click(bench, wart(1)).isCancelled()).isTrue();
  }

  @Test
  void inPlainSightTheHarvestIsLeftToHarvestMoon() {
    bench.ability("herbalism", "stealth", AbilitySlot.SECOND, 3);
    bench.upgrade("herbalism", HarvestMoon.class, 1);
    bench.player.removeEffect(Id.minecraft("invisibility"));

    assertThat(HerbalismG1Fixtures.click(bench, wart(1)).isCancelled()).isFalse();
  }

  private BlockRef wart(int x) {
    bench.world.set(new BlockPos(x, 61, 2), FakeBlockState.of("nether_wart").with("age", "7"));
    return bench.world.blockAt(x, 61, 2);
  }
}
