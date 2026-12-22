package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SiftingFistsTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private BlockRef block;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillDiscovery.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    block = bench.world.blockAt(0, SignatureBench.Y, 1);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SiftingFists learn(int level) {
    bench.ability("unarmed", "discovery", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "discovery", AbilitySlot.THIRD, SiftingFists.class);
  }

  // The server removes the block between the break and the pending item list.
  private BlockDropItemEvent dig(String type, String... drops) {
    block.setState(FakeBlockState.of(type), false);
    BlockStateRef before = block.state();
    assertThat(bench.breakBlock(block).dropItems()).isTrue();
    block.setType(Id.minecraft("air"), false);
    List<ItemEntityRef> items = Arrays.stream(drops)
        .map(name -> bench.world.createItemEntity(block.center().position(), FakeItem.of(name))).toList();
    return new BlockDropItemEvent(bench.player, block, before, items);
  }

  @ParameterizedTest
  @ValueSource(strings = {"gravel", "sand", "red_sand", "dirt", "coarse_dirt", "rooted_dirt"})
  void aFindReplacesTheOnlyPendingDrop(String type) {
    learn(1).getConfig().chanceByLevel[0] = 1D;
    BlockDropItemEvent drops = dig(type, type);
    ItemEntityRef original = drops.items().getFirst();

    bench.adapt.post(drops);

    assertThat(bench.world.items()).isEmpty();
    assertThat(drops.items()).containsExactly(original);
    assertThat(original.item().type().path()).isIn("brick", "clay_ball", "bone", "flint", "string", "coal");
    assertThat(original.item().amount()).isBetween(1, 2);
    assertThat(bench.count(Id.minecraft(type))).isZero();
  }

  @Test
  void aNaturalFlintDropDoesNotLeaveAnotherFindOnTheGround() {
    learn(1).getConfig().chanceByLevel[0] = 1D;
    BlockDropItemEvent drops = dig("gravel", "flint", "stick");
    ItemEntityRef original = drops.items().getFirst();
    var oldStack = original.item();

    bench.adapt.post(drops);

    assertThat(drops.items()).hasSize(2);
    assertThat(original.item()).isNotSameAs(oldStack);
    assertThat(drops.items().getLast().item().type()).isEqualTo(Id.minecraft("stick"));
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void aMissPreservesTheDrop() {
    learn(1).getConfig().chanceByLevel[0] = 0D;
    BlockDropItemEvent drops = dig("gravel", "gravel");
    var stack = drops.items().getFirst().item();

    bench.adapt.post(drops);

    assertThat(drops.items()).hasSize(1);
    assertThat(drops.items().getFirst().item()).isSameAs(stack);
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void noPayoutWithoutAnEligiblePendingItem() {
    learn(1).getConfig().chanceByLevel[0] = 1D;
    block.setType(Id.minecraft("sand"), false);
    bench.adapt.post(new BlockBreakEvent(bench.player, block, false, 0));
    assertThat(bench.adapt.post(dig("gravel")).items()).isEmpty();
    assertUnchanged(dig("stone", "stone"), "stone");
    assertUnchanged(dig("sand", "stick"), "stick");
    BlockDropItemEvent cancelled = dig("dirt", "dirt");
    cancelled.setCancelled(true);
    assertUnchanged(cancelled, "dirt");
    bench.player.setGameMode(GameMode.CREATIVE);
    assertUnchanged(dig("gravel", "gravel"), "gravel");
    bench.player.setGameMode(GameMode.SURVIVAL);
    bench.player.holding(FakeItem.of("iron_shovel"));
    assertUnchanged(dig("sand", "sand"), "sand");
    assertThat(bench.world.items()).isEmpty();
  }

  @Test
  void playerPlacedGravelStillCannotBeFarmedAfterItsRemoval() {
    learn(1).getConfig().chanceByLevel[0] = 1D;
    moves.place(0, SignatureBench.Y, 1, "gravel");
    assertUnchanged(dig("gravel", "gravel"), "gravel");
    assertThat(bench.world.items()).isEmpty();
  }

  private void assertUnchanged(BlockDropItemEvent drops, String type) {
    bench.adapt.post(drops);
    assertThat(drops.items()).hasSize(1);
    assertThat(drops.items().getFirst().item().type()).isEqualTo(Id.minecraft(type));
  }

  @Test
  void theTopLevelChanceIsThirtyPercent() {
    assertThat(learn(3).getConfig().chanceByLevel[2]).isEqualTo(0.30D);
  }
}
