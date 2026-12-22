package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHarvest;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Herbalism, first ability: Thresher's Fist harvests ripe crops with a punch. */
class ThreshersFistTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillHerbalism.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private ThreshersFist learn(int level) {
    bench.ability("unarmed", "herbalism", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "herbalism", AbilitySlot.FIRST, ThreshersFist.class);
  }

  private BlockRef crop(int x, int z) {
    bench.world.set(new BlockPos(x, SignatureBench.Y, z), FakeBlockState.of("wheat").with("age", "7"));
    return bench.world.blockAt(x, SignatureBench.Y, z);
  }

  @Test
  void theTopRankReachesTheEdgeOfAnIrrigatedField() {
    learn(3);
    BlockRef punched = crop(0, 1);
    BlockRef far = crop(4, 5);
    BlockRef beyond = crop(5, 5);
    moves.punch(punched);
    assertThat(HerbalismHarvest.isMature(far)).isFalse();
    assertThat(HerbalismHarvest.isMature(beyond)).isTrue();
  }

  @Test
  void aPunchHarvestsOnlyTheRipeCropItHitsAtTheFirstLevel() {
    learn(1);
    BlockRef punched = crop(0, 1);
    BlockRef beside = crop(1, 1);

    moves.punch(punched);

    assertThat(HerbalismHarvest.isMature(punched)).isFalse();
    assertThat(HerbalismHarvest.isMature(beside)).isTrue();
    assertThat(bench.count(Id.minecraft("wheat"))).isEqualTo(1);
  }

  @Test
  void theTopLevelClearsTheCropsBesideIt() {
    learn(3);
    BlockRef punched = crop(0, 1);
    BlockRef left = crop(1, 1);
    BlockRef right = crop(-1, 1);

    moves.punch(punched);

    assertThat(HerbalismHarvest.isMature(left)).isFalse();
    assertThat(HerbalismHarvest.isMature(right)).isFalse();
    assertThat(bench.count(Id.minecraft("wheat"))).isEqualTo(3);
  }

  @Test
  void aHoldingHandHarvestsNothing() {
    learn(3);
    BlockRef punched = crop(0, 1);
    bench.player.holding(FakeItem.of("stick"));

    moves.punch(punched);

    assertThat(HerbalismHarvest.isMature(punched)).isTrue();
  }
}
