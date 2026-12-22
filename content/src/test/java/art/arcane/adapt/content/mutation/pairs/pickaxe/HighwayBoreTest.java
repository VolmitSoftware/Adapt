package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.nether.NetherNetherrackMason;
import art.arcane.adapt.content.adaptation.pickaxe.upgraded.Earthshaker;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Pickaxes leading Nether, first ability: Highway Bore bores nether stone, speeds it up and seals the lava it opens. */
class HighwayBoreTest {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id OBSIDIAN = Id.minecraft("obsidian");
  private static final Id BLACKSTONE = Id.minecraft("blackstone");
  private static final Id NETHERRACK = Id.minecraft("netherrack");
  private static final int FACE_Z = 2;
  private static final int WAIT = 24;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillPickaxes.class, SkillNether.class));
    bench.kit.mutate("pickaxe", "nether");
    PickaxeKit.pickaxe(bench);
    PickaxeKit.learn(bench, "pickaxe", Earthshaker.class, 1);
    PickaxeKit.learn(bench, "nether", NetherNetherrackMason.class, 1);
    bench.player.setSneaking(true);
    for (int x = -4; x <= 4; x++) {
      for (int y = 56; y <= 64; y++) {
        for (int z = 1; z <= 5; z++) {
          bench.world.set(x, y, z, "netherrack");
        }
      }
    }
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void netherStoneBoresThreeByThreeAtLevelOne() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);

    bore();

    for (int x = -1; x <= 1; x++) {
      for (int y = 59; y <= 61; y++) {
        assertThat(air(x, y)).as("%d,%d", x, y).isTrue();
      }
    }
    assertThat(air(2, 60)).isFalse();
    assertThat(air(0, 62)).isFalse();
    assertThat(air(0, 58)).isFalse();
  }

  @Test
  void theFaceStaysThreeByThreeAtLevelThree() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);

    bore();

    assertThat(air(1, 61)).isTrue();
    assertThat(air(2, 60)).isFalse();
    assertThat(air(0, 62)).isFalse();
  }

  @Test
  void soulSandMagmaAndNetherOresJoinTheBore() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);
    bench.world.set(1, 60, FACE_Z, "soul_sand").set(-1, 60, FACE_Z, "magma_block").set(0, 61, FACE_Z, "nether_quartz_ore")
        .set(0, 59, FACE_Z, "nether_gold_ore");

    bore();

    assertThat(air(1, 60)).isTrue();
    assertThat(air(-1, 60)).isTrue();
    assertThat(air(0, 61)).isTrue();
    assertThat(air(0, 59)).isTrue();
  }

  @Test
  void withoutTheAbilityNetherStoneIsNotBored() {
    bore();

    assertThat(air(1, 60)).isFalse();
    assertThat(air(0, 61)).isFalse();
  }

  @Test
  void aPlacedNetherrackNeverBores() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    PlacedBlocks placed = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(bench.world.blockAt(0, 60, FACE_Z), null);

      bore();
    } finally {
      placed.uninstall();
    }

    assertThat(air(1, 60)).isFalse();
    assertThat(air(0, 61)).isFalse();
  }

  @Test
  void aBoreWithoutSneakingBreaksOneBlock() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    bench.player.setSneaking(false);

    bore();

    assertThat(air(1, 60)).isFalse();
  }

  @Test
  void netherStoneSpeedGrowsWithTheLevel() {
    PickaxeKit.learn(bench, "nether", NetherNetherrackMason.class, 1);
    double plain = speedAfterHit();
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);
    double first = speedAfterHit();
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 2);
    double second = speedAfterHit();
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    double third = speedAfterHit();

    assertThat(first).isGreaterThan(plain);
    assertThat(second).isGreaterThan(first);
    assertThat(third).isGreaterThan(second);
  }

  @Test
  void theSpeedEndsWhenTheNextBlockIsNotNetherStone() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    double bored = speedAfterHit();

    hit(bench.world.set(3, 60, 1, "obsidian").blockAt(3, 60, 1));
    bench.advance(2);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isLessThan(bored);
  }

  @Test
  void lavaTouchingTheBoredFaceTurnsToObsidian() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);
    source(0, 62, FACE_Z);
    source(2, 60, FACE_Z);

    bore();

    assertThat(type(0, 62)).isEqualTo(OBSIDIAN);
    assertThat(type(2, 60)).isEqualTo(OBSIDIAN);
  }

  @Test
  void lavaFarBehindTheWallsStaysUntilLevelThree() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 2);
    source(0, 63, FACE_Z);
    flow(3, 60, FACE_Z);

    bore();

    assertThat(type(0, 63)).isEqualTo(LAVA);
    assertThat(type(3, 60)).isEqualTo(LAVA);
  }

  @Test
  void levelThreeSealsBehindTheWallsSourcesToObsidianAndFlowsToBlackstone() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    source(0, 63, FACE_Z);
    flow(3, 60, FACE_Z);
    flow(1, 62, FACE_Z);

    bore();

    assertThat(type(0, 63)).isEqualTo(OBSIDIAN);
    assertThat(type(3, 60)).isEqualTo(BLACKSTONE);
    assertThat(type(1, 62)).isEqualTo(LAVA);
  }

  @Test
  void aBoreSealsNoMoreThanTheCap() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);
    int cap = bench.handler("pickaxe", "nether", AbilitySlot.FIRST, HighwayBore.class).getConfig().sealCapPerBore;
    int lava = 0;
    for (int y = 59; y <= 61; y++) {
      for (int x = -1; x <= 1; x++) {
        source(x, y, FACE_Z + 1);
        lava++;
      }
      source(-2, y, FACE_Z);
      source(2, y, FACE_Z);
      lava += 2;
    }
    for (int x = -1; x <= 1; x++) {
      source(x, 62, FACE_Z);
      source(x, 58, FACE_Z);
      lava += 2;
    }

    bore();

    assertThat(count(OBSIDIAN)).isEqualTo(cap);
    assertThat(count(LAVA)).isEqualTo(lava - cap);
  }

  @Test
  void aStoneBoreSealsNothing() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 3);
    for (int x = -4; x <= 4; x++) {
      for (int y = 56; y <= 64; y++) {
        bench.world.set(x, y, FACE_Z, "stone");
      }
    }
    source(0, 62, FACE_Z);

    bore();

    assertThat(air(1, 60)).isTrue();
    assertThat(type(0, 62)).isEqualTo(LAVA);
  }

  @Test
  void theBoreSendsItsCueWithTheSealCount() {
    bench.kit.learn("pickaxe", "nether", AbilitySlot.FIRST, 1);
    List<AdaptEffectEvent> cues = PickaxeKit.sent(bench, PickaxesDeclarations.CUE_HIGHWAY_BORE);
    source(0, 62, FACE_Z);

    bore();

    assertThat(cues).hasSize(1);
    assertThat(cues.getFirst().args().integer("sealed", 0)).isEqualTo(1);
    assertThat(cues.getFirst().args().id("block", null)).isEqualTo(NETHERRACK);
  }

  private double speedAfterHit() {
    hit(bench.world.blockAt(0, 60, 1));
    bench.advance(2);
    return bench.player.attributeValue(Attributes.BLOCK_BREAK_SPEED);
  }

  private void hit(BlockRef block) {
    bench.adapt.post(new BlockDamageEvent(bench.player, block, bench.player.inventory().mainHand(), false));
  }

  private void source(int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("lava").with("level", "0"));
  }

  private void flow(int x, int y, int z) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("lava").with("level", "3"));
  }

  private Id type(int x, int y) {
    return bench.world.blockAt(x, y, FACE_Z).type();
  }

  private int count(Id type) {
    int total = 0;
    for (int x = -4; x <= 4; x++) {
      for (int y = 56; y <= 64; y++) {
        for (int z = 1; z <= 5; z++) {
          if (bench.world.blockAt(x, y, z).type().equals(type)) {
            total++;
          }
        }
      }
    }
    return total;
  }

  private boolean air(int x, int y) {
    return bench.world.blockAt(x, y, FACE_Z).isAir();
  }

  private void bore() {
    BlockRef origin = bench.world.blockAt(0, 60, FACE_Z);
    bench.breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    bench.advance(WAIT);
  }
}
