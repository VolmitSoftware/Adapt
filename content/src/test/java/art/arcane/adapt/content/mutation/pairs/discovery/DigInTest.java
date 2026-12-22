package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Excavation, third ability: Dig In turns digging under threat into armor. */
class DigInTest {
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private DigIn digIn;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillExcavation.class));
    bench.player.inventory().setMainHand(FakeItem.tool("iron_shovel", 250));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aDigWhileAZombieIsNearAddsAPoint() {
    learn(1);
    DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    List<AdaptEffectEvent> cues = DiscoveryBench.cues(bench, "dig_in");

    dig(1);

    assertThat(armor()).isEqualTo(1D);
    assertThat(cues).hasSize(1);
  }

  @Test
  void aDigWithNothingHuntingYouAddsNothing() {
    learn(3);
    DiscoveryMob.zombie(bench, 30.5D, 0.5D);

    dig(3);

    assertThat(armor()).isZero();
  }

  @Test
  void theLayerStopsAtTheLevelCapAndAHigherLevelHoldsMore() {
    learn(1);
    DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    dig(10);
    assertThat(armor()).isEqualTo(4D);

    bench.kit.learn("discovery", "excavation", AbilitySlot.THIRD, 3);
    dig(10);

    assertThat(armor()).isEqualTo(8D);
  }

  @Test
  void placedBlocksAndDigsWithoutAShovelCountForNothing() {
    learn(1);
    DiscoveryMob.zombie(bench, 6.5D, 0.5D);
    BlockRef placed = bench.world.set(2, Y - 1, 0, "dirt").blockAt(2, Y - 1, 0);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, bench.player);
      bench.breakBlock(placed);
    } finally {
      store.uninstall();
    }
    bench.player.inventory().setMainHand(FakeItem.tool("iron_pickaxe", 250));
    dig(2);

    assertThat(armor()).isZero();
  }

  @Test
  void theLayerHoldsSixSecondsThenFallsAPointEveryTwo() {
    DigIn.Config config = new DigIn.Config();
    DigIn.Layer layer = new DigIn.Layer();
    layer.set(6, 0L);

    assertThat(layer.points(7_999L, config)).isEqualTo(6);
    assertThat(layer.points(8_000L, config)).isEqualTo(5);
    assertThat(layer.points(9_999L, config)).isEqualTo(5);
    assertThat(layer.points(10_000L, config)).isEqualTo(4);
    assertThat(layer.points(60_000L, config)).isZero();
  }

  private void learn(int level) {
    bench.ability("discovery", "excavation", AbilitySlot.THIRD, level);
    digIn = bench.handler("discovery", "excavation", AbilitySlot.THIRD, DigIn.class);
  }

  /** Breaks {@code count} natural dirt blocks beside the player with whatever is in hand. */
  private void dig(int count) {
    for (int i = 0; i < count; i++) {
      BlockRef block = bench.world.set(1, Y - 1 - i, 1, "dirt").blockAt(1, Y - 1 - i, 1);
      bench.breakBlock(block);
    }
  }

  private double armor() {
    digIn.update(bench.player);
    bench.advance(1);
    AttributeMod mod = bench.player.modifier(Attributes.ARMOR,
        AdaptAttributeService.get().modifierKey(digIn.getId().toString(), "armor"));
    return mod == null ? 0D : mod.amount();
  }
}
