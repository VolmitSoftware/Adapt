package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBrewing;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Brewing leading Herbalism, second ability: Tonic Rain grows crops under a healing splash. */
class TonicRainTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    BrewTestKit.Owners.install();
    bench = new SignatureBench(data, List.of(SkillBrewing.class, SkillHerbalism.class));
    BrewTestKit.registries(bench.platform);
  }

  @AfterEach
  void stop() {
    bench.close();
    BrewTestKit.Owners.uninstall();
  }

  @Test
  void aHealingSplashGrowsTheWheatItLandsOnOneStage() {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, 1);
    bench.handler("brewing", "herbalism", AbilitySlot.SECOND, TonicRain.class);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"));

    assertThat(wheat.state().age()).isEqualTo(2);
  }

  @Test
  void theTopLevelGrowsThreeStages() {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, 3);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "regeneration"));

    assertThat(wheat.state().age()).isEqualTo(4);
  }

  @Test
  void aPoisonSplashGrowsNothing() {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, 3);
    BlockRef wheat = crop(3, 3);

    splashAt(wheat, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "poison"));

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  @Test
  void theSameHealingSplashFromAnotherBrewerDoesNotGrowCrops() {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, 3);
    BlockRef wheat = crop(3, 3);
    var other = bench.platform.player("OtherBrewer", 6.5D, SignatureBench.Y, 6.5D);

    splashAt(wheat, BrewTestKit.brewed(other, Potions.Type.SPLASH, "healing"));

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  @Test
  void aCancelledHealingSplashDoesNotGrowCrops() {
    bench.ability("brewing", "herbalism", AbilitySlot.SECOND, 3);
    BlockRef wheat = crop(3, 3);
    bench.adapt.bus().register(this, PotionSplashEvent.class, EventPriority.HIGHEST,
        event -> event.setCancelled(true));

    splashAt(wheat, BrewTestKit.brewed(bench.player, Potions.Type.SPLASH, "healing"));

    assertThat(wheat.state().age()).isEqualTo(1);
  }

  private BlockRef crop(int x, int z) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", "1"));
    return bench.world.blockAt(x, SignatureBench.Y, z);
  }

  private void splashAt(BlockRef block, ItemRef potion) {
    BrewTestKit.splash(bench, potion, block.center());
  }
}
