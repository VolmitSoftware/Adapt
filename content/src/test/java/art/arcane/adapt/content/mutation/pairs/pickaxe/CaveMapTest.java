package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeQuarrySense;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Discovery, third ability: Cave Map outlines a cave when a pickaxe breaks into it. */
class CaveMapTest {
  @TempDir
  Path data;

  /** A block the test world keeps, standing in for cave air, which a test world reads back as plain air. */
  private static final String POCKET = "amethyst_block";

  private SignatureBench bench;
  private DiscoveryDisplays displays;
  private CaveMap map;
  private String channel;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillDiscovery.class));
    bench.kit.mutate("pickaxe", "discovery");
    PickaxeKit.pickaxe(bench);
    displays = DiscoveryDisplays.install();
    for (int x = -8; x <= 16; x++) {
      for (int z = -8; z <= 16; z++) {
        bench.world.set(x, 57, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private void learn(int level) {
    bench.kit.learn("pickaxe", "discovery", AbilitySlot.THIRD, level);
    map = bench.handler("pickaxe", "discovery", AbilitySlot.THIRD, CaveMap.class);
    channel = map.getId().toString();
    map.getConfig().caveAirKinds = new String[]{POCKET};
  }

  /** A pocket of cave air behind the stone block at x 2, which is the block the test breaks. */
  private BlockRef pocket(int cells) {
    for (int index = 0; index < cells; index++) {
      bench.world.set(3 + index % 3, 61 + (index / 3) % 3, index / 9, POCKET);
    }
    return bench.world.set(2, 61, 0, "stone").blockAt(2, 61, 0);
  }

  /** Breaks the block, then lets real time pass while the ticks advance, since the scan runs on worker time. */
  private void breakInto(BlockRef block) {
    PickaxeKit.mine(bench, block);
    for (int round = 0; round < 120; round++) {
      bench.advance(2);
      try {
        Thread.sleep(25L);
      } catch (InterruptedException interrupted) {
        Thread.currentThread().interrupt();
      }
    }
  }

  private long marks(String path) {
    return displays.on(channel).stream().filter((DiscoveryDisplays.Shown shown) -> shown.block().path().equals(path)).count();
  }

  @Test
  void firesOnlyOnACaveBreakthrough() {
    learn(1);
    bench.world.set(4, 60, 1, "iron_ore");
    BlockRef solid = bench.world.set(2, 61, 0, "stone").blockAt(2, 61, 0);

    breakInto(solid);
    assertThat(displays.on(channel)).isEmpty();

    breakInto(pocket(10));

    assertThat(displays.keys(channel)).contains("ore-4:60:1");
  }

  @Test
  void aPocketTooSmallIsNotACave() {
    learn(1);
    bench.world.set(4, 60, 1, "iron_ore");

    breakInto(pocket(5));

    assertThat(displays.on(channel)).isEmpty();
  }

  @Test
  void markersTakeTheirKindsColour() {
    learn(1);
    bench.world.set(4, 60, 1, "iron_ore");
    bench.world.set(3, 60, 3, "lava");
    bench.world.set(5, 60, 3, "water");
    bench.world.set(2, 57, 0, "air");

    breakInto(pocket(10));

    assertThat(colour("iron_ore")).isEqualTo(PickaxeQuarrySense.oreColor(Id.minecraft("iron_ore")));
    assertThat(colour("lava")).isEqualTo(SkillMaterial.TRAGOUL_BLOOD);
    assertThat(colour("blue_stained_glass")).isEqualTo(SkillMaterial.SEABORNE_WATER);
    assertThat(colour("white_stained_glass")).isEqualTo(SkillMaterial.UNARMED_WARM_WHITE);
  }

  @Test
  void aBuriedOreIsNotMapped() {
    learn(1);
    bench.world.set(4, 60, 1, "iron_ore");
    for (int x = 3; x <= 5; x++) {
      for (int y = 59; y <= 61; y++) {
        for (int z = 0; z <= 2; z++) {
          if (bench.world.blockAt(x, y, z).type().path().equals("air")) {
            bench.world.set(x, y, z, "stone");
          }
        }
      }
    }
    bench.world.set(4, 60, 1, "iron_ore");

    breakInto(pocket(10));

    assertThat(displays.keys(channel)).doesNotContain("ore-4:60:1");
  }

  @Test
  void theMarkerCapHoldsTheNearestOnly() {
    learn(1);
    map.getConfig().markers = 3;
    for (int index = 0; index < 8; index++) {
      bench.world.set(index, 58, 4, "lava");
    }

    breakInto(pocket(10));

    assertThat(displays.on(channel)).hasSize(3);
  }

  @Test
  void theCooldownFollowsTheLevel() {
    learn(1);
    assertThat(map.cooldownMillis(1)).isEqualTo(20_000L);
    assertThat(map.cooldownMillis(2)).isEqualTo(15_000L);
    assertThat(map.cooldownMillis(3)).isEqualTo(10_000L);
    bench.world.set(4, 60, 1, "iron_ore");

    breakInto(pocket(10));
    int first = displays.on(channel).size();
    displays.shown.clear();
    bench.world.set(5, 60, 2, "gold_ore");
    breakInto(bench.world.set(2, 61, 0, "stone").blockAt(2, 61, 0));

    assertThat(first).isPositive();
    assertThat(displays.on(channel)).isEmpty();
  }

  @Test
  void levelOneMapsOnlyItsOwnRadius() {
    learn(1);
    map.getConfig().radiusByLevel = new int[]{3, 8, 8};
    bench.world.set(4, 60, 1, "iron_ore");
    bench.world.set(2, 61, 5, "iron_ore");

    breakInto(pocket(10));

    assertThat(displays.keys(channel)).contains("ore-4:60:1").doesNotContain("ore-2:61:5");
  }

  @Test
  void aHigherLevelMapsFarther() {
    learn(3);
    map.getConfig().radiusByLevel = new int[]{3, 8, 8};
    bench.world.set(4, 60, 1, "iron_ore");
    bench.world.set(2, 61, 5, "iron_ore");

    breakInto(pocket(10));

    assertThat(displays.keys(channel)).contains("ore-4:60:1", "ore-2:61:5");
  }

  @Test
  void aTinyBudgetStaysWithinItsChecks() {
    learn(1);
    map.getConfig().maxBlockChecks = 1;
    map.getConfig().denseRadius = 0;
    bench.world.set(12, 61, 0, "lava");

    breakInto(pocket(10));

    assertThat(displays.on(channel)).isEmpty();
  }

  @Test
  void aBreakthroughSendsItsCue() {
    learn(1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_CAVE_MAP);

    breakInto(pocket(10));

    assertThat(cues).hasSize(1);
  }

  private Rgb colour(String path) {
    return displays.on(channel).stream().filter((DiscoveryDisplays.Shown shown) -> shown.block().path().equals(path))
        .map(DiscoveryDisplays.Shown::color).findFirst().orElseThrow();
  }
}
