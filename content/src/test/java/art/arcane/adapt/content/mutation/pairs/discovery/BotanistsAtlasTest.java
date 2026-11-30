package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Herbalism, first ability: Botanist's Atlas gifts native plants and outlines rare ones. */
class BotanistsAtlasTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHerbalism.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aNewBiomeGivesANativePlant() {
    BotanistsAtlas atlas = learn(1);
    DiscoveryBench.seeded(bench, "botanists-atlas");

    atlas.onTick();
    bench.advance(2);

    assertThat(bench.count(Id.minecraft("wheat_seeds"))).isEqualTo(1);
  }

  @Test
  void aRarePlantNearbyIsOutlined() {
    BotanistsAtlas atlas = learn(1);
    bench.world.set(new BlockPos(5, SignatureBench.Y, 0), FakeBlockState.of("spore_blossom"));

    atlas.onTick();
    bench.advance(2);

    assertThat(DiscoveryBench.cued(bench)).isTrue();
  }

  @Test
  void eachBiomeHasItsPlant() {
    assertThat(BotanistsAtlas.nativePlant("birch_forest")).isEqualTo("birch_sapling");
    assertThat(BotanistsAtlas.nativePlant("desert")).isEqualTo("cactus");
    assertThat(BotanistsAtlas.nativePlant("windswept_hills")).isEqualTo("oak_sapling");
  }

  private BotanistsAtlas learn(int level) {
    bench.ability("discovery", "herbalism", AbilitySlot.FIRST, level);
    return bench.handler("discovery", "herbalism", AbilitySlot.FIRST, BotanistsAtlas.class);
  }
}
