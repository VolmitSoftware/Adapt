package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.GrownLedger;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.platform.event.block.BlockBurnEvent;
import art.arcane.adapt.platform.event.entity.EntityChangeBlockEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismArchitectBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Herbalism leading Architect, third ability: tracked build blocks destroyed by the world grow back. */
class LivingMortarTest {
  private static final Id STONE = Id.minecraft("stone_bricks");
  private static final int L1_TICKS = 400;
  private static final int L3_TICKS = 120;
  private static final int GROW = 10;

  @TempDir
  Path data;

  private HerbalismArchitectBench pair;

  @BeforeEach
  void start() {
    pair = new HerbalismArchitectBench(data);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  @Test
  void aTrackedBlockBlownOutGrowsBackFromTheSupplyAfterTheDelay() {
    pair.learn(AbilitySlot.THIRD, 1, LivingMortar.class);
    BlockRef wall = tracked(5, "stone_bricks");
    pair.give(10, "stone_bricks", 1);

    EntityExplodeEvent blast;
    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      blast = explode("creeper", wall);
      assertThat(blast.blocks()).doesNotContain(wall);
      assertThat(wall.isAir()).isTrue();

      pair.bench.advance(L1_TICKS - 20);
      assertThat(wall.isAir()).isTrue();
      pair.bench.advance(20 + GROW + 2);
      assertThat(cues.sent(LivingMortar.CUE)).isTrue();
    }

    assertThat(wall.type()).isEqualTo(STONE);
    assertThat(pair.count("stone_bricks")).isZero();
    assertThat(GrownLedger.build(wall)).isNotNull();
  }

  @Test
  void aHigherLevelRegrowsSooner() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef wall = tracked(5, "stone_bricks");
    pair.give(10, "stone_bricks", 1);

    explode("creeper", wall);
    pair.bench.advance(L3_TICKS + GROW + 2);

    assertThat(wall.type()).isEqualTo(STONE);
  }

  @Test
  void witherDamageRegrowsAtHalfSpeed() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef wall = tracked(5, "stone_bricks");
    pair.give(10, "stone_bricks", 1);

    explode("wither", wall);
    pair.bench.advance(L3_TICKS + GROW + 2);
    assertThat(wall.isAir()).isTrue();
    pair.bench.advance(L3_TICKS);

    assertThat(wall.type()).isEqualTo(STONE);
  }

  @Test
  void untrackedAndPlayerBrokenBlocksDoNotRegrow() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef natural = pair.set(4, Y, 4, "stone_bricks");
    BlockRef broken = tracked(6, "stone_bricks");
    pair.give(10, "stone_bricks", 2);

    pair.bench.breakBlock(broken);
    pair.bench.world.set(6, Y, 4, "air");
    EntityExplodeEvent blast = explode("creeper", natural);
    pair.bench.advance(L3_TICKS + GROW + 2);

    assertThat(blast.blocks()).contains(natural);
    assertThat(GrownLedger.build(broken)).isNull();
    assertThat(broken.isAir()).isTrue();
    assertThat(pair.count("stone_bricks")).isEqualTo(2);
  }

  @Test
  void livingBlocksRegrowFreeAndOthersWaitForSupply() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef leaves = tracked(5, "oak_leaves");
    BlockRef wall = tracked(6, "stone_bricks");

    EntityExplodeEvent blast = explode("creeper", leaves, wall);
    pair.bench.advance(L3_TICKS + GROW + 20);

    assertThat(blast.blocks()).isEmpty();
    assertThat(leaves.type().path()).isEqualTo("oak_leaves");
    assertThat(wall.isAir()).isTrue();

    pair.give(10, "stone_bricks", 1);
    pair.bench.advance(220 + GROW);
    assertThat(wall.type()).isEqualTo(STONE);
    assertThat(pair.count("stone_bricks")).isZero();
  }

  @Test
  void fireAndMobsCountButTheirBlocksDropNothing() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef burnt = tracked(5, "oak_planks");
    BlockRef taken = tracked(6, "stone_bricks");
    pair.give(10, "oak_planks", 1);
    pair.give(11, "stone_bricks", 1);
    FakeLiving enderman = mob("enderman");

    BlockBurnEvent burn = pair.bench.adapt.post(new BlockBurnEvent(burnt, pair.at(5, Y + 1, 4)));
    EntityChangeBlockEvent pickup = pair.bench.adapt.post(new EntityChangeBlockEvent(enderman, taken, FakeBlockState.of("air")));

    assertThat(burn.isCancelled() && pickup.isCancelled()).isTrue();
    assertThat(burnt.isAir() && taken.isAir()).isTrue();
    assertThat(pair.bench.world.items()).isEmpty();
    pair.bench.advance(L3_TICKS + GROW + 20);
    assertThat(burnt.type().path()).isEqualTo("oak_planks");
    assertThat(taken.type()).isEqualTo(STONE);
  }

  @Test
  void containersAndBedsNeverRegrow() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef bed = tracked(5, "red_bed");
    BlockRef tnt = tracked(6, "tnt");

    EntityExplodeEvent blast = explode("creeper", bed, tnt);

    assertThat(blast.blocks()).containsExactly(bed, tnt);
    assertThat(bed.type().path()).isEqualTo("red_bed");
  }

  @Test
  void aClaimStopsTheRegrowthAndKeepsTheSupply() {
    pair.learn(AbilitySlot.THIRD, 3, LivingMortar.class);
    BlockRef wall = tracked(5, "stone_bricks");
    pair.give(10, "stone_bricks", 1);
    explode("creeper", wall);
    HerbalismArchitectBench.ClaimEastOf claim = new HerbalismArchitectBench.ClaimEastOf(5D);
    AdaptApi.protection().register(claim);
    try {
      pair.bench.advance(L3_TICKS + GROW + 2);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(wall.isAir()).isTrue();
    assertThat(pair.count("stone_bricks")).isOne();
  }

  @Test
  void aPaidArchitectBatchIsTrackedAndAPlainPlacementIsNot() {
    pair.learn(AbilitySlot.THIRD, 1, LivingMortar.class);
    BlockRef laid = pair.at(5, Y, 4);
    BlockRef plain = pair.set(6, Y, 4, "stone_bricks");
    pair.give(10, "stone_bricks", 1);

    BuildBatches.start(BuildBatch.of(pair.builder, pair.bench.player).place(laid, FakeBlockState.of("stone_bricks")).build());
    pair.bench.advance(5);

    assertThat(laid.type()).isEqualTo(STONE);
    GrownLedger.Build record = GrownLedger.build(laid);
    assertThat(record).isNotNull();
    assertThat(record.tool()).isEqualTo(MasterBuilder.ID);
    assertThat(record.paid()).extracting(ItemRef::type).containsExactly(STONE);
    assertThat(GrownLedger.build(plain)).isNull();
  }

  /** A block of {@code type} at x {@code x} that the bench player laid with Master Builder. */
  private BlockRef tracked(int x, String type) {
    BlockRef block = pair.set(x, Y, 4, type);
    GrownLedger.recordBuild(block, pair.bench.player.uuid(), MasterBuilder.ID,
        List.of(new FakeItem(block.state().placementItem(), 1)));
    return block;
  }

  private EntityExplodeEvent explode(String source, BlockRef... blocks) {
    FakeLiving entity = mob(source);
    return pair.bench.adapt.post(new EntityExplodeEvent(entity, entity.location(), List.of(blocks), 1F));
  }

  private FakeLiving mob(String type) {
    FakeLiving mob = pair.bench.world.add(new FakeLiving(Id.minecraft(type), new Loc(pair.bench.world, 5.5D, Y, 7.5D)));
    pair.bench.platform.host().track(mob);
    return mob;
  }
}
