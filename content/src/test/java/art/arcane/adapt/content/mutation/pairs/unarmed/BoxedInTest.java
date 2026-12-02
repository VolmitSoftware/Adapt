package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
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

/** Unarmed leading Architect, first ability: Boxed In walls up a thrown mob. */
class BoxedInTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillArchitect.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private BoxedIn learn(int level) {
    bench.ability("unarmed", "architect", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "architect", AbilitySlot.FIRST, BoxedIn.class);
  }

  private void throwIntoWall() {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("stone"));
    bench.player.inventory().setItem(1, FakeItem.of("dirt").copyWithAmount(16));
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);
  }

  @Test
  void aMobThrownIntoAWallIsBoxedInForTwoSecondsAtTheFirstLevel() {
    learn(1);

    throwIntoWall();

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).type()).isEqualTo(Id.minecraft("dirt"));
    bench.advance(40);
    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).isAir()).isTrue();
    assertThat(bench.count(Id.minecraft("dirt"))).isEqualTo(16);
  }

  @Test
  void theTopLevelHoldsTheBoxForFourSeconds() {
    learn(3);

    throwIntoWall();
    bench.advance(60);

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void aShulkerBoxWithItemsIsNeverTaken() {
    learn(1);
    FakeItem box = new FakeItem(Id.minecraft("shulker_box"), 1);
    box.store(FakeItem.of("diamond"));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("stone"));
    bench.player.inventory().setItem(1, box);
    bench.player.inventory().setItem(2, FakeItem.of("dirt").copyWithAmount(16));
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);

    assertThat(bench.player.inventory().item(1).amount()).isEqualTo(1);
    assertThat(bench.player.inventory().item(1).storedItems()).hasSize(1);
    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).type()).isEqualTo(Id.minecraft("dirt"));
  }

  @Test
  void blocksComingBackToAPlayerWhoLeftDropWhereTheBoxStood() {
    learn(1);
    throwIntoWall();
    bench.player.setOnline(false);

    bench.advance(41);

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).isAir()).isTrue();
    assertThat(bench.player.inventory().contains(Id.minecraft("dirt"), 16)).isFalse();
    assertThat(bench.world.entities()).filteredOn((EntityRef entity) -> entity instanceof ItemEntityRef drop
        && drop.item().type().equals(Id.minecraft("dirt"))).isNotEmpty();
  }

  @Test
  void withoutBlocksOnTheHotbarNothingIsBuilt() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of("stone"));

    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);

    assertThat(bench.world.blockAt(1, SignatureBench.Y, 2).isAir()).isTrue();
  }
}
