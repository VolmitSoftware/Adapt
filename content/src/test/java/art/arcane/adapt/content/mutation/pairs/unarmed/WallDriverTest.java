package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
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
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Pickaxe, second ability: Wall Driver breaks stone with a thrown creature. */
class WallDriverTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillPickaxes.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private WallDriver learn(int level) {
    bench.ability("unarmed", "pickaxe", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "pickaxe", AbilitySlot.SECOND, WallDriver.class);
  }

  private void throwIntoWall(String wall) {
    bench.world.set(new BlockPos(0, SignatureBench.Y, 3), FakeBlockState.of(wall));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 3), FakeBlockState.of(wall));
    bench.world.set(new BlockPos(0, SignatureBench.Y, 4), FakeBlockState.of(wall));
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.3D, 1D), false);
  }

  @Test
  void aThrownCreatureBreaksAOneBlockHoleAtTheFirstLevel() {
    learn(1);
    double before = zombie.damageTaken();

    throwIntoWall("stone");

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 3).isAir()).isTrue();
    assertThat(bench.world.blockAt(0, SignatureBench.Y, 4).isAir()).isFalse();
    assertThat(zombie.damageTaken() - before).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void theTopLevelBreaksTwoDeep() {
    learn(3);

    throwIntoWall("stone");

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 4).isAir()).isTrue();
  }

  @Test
  void woodIsNotBroken() {
    learn(3);

    throwIntoWall("oak_planks");

    assertThat(bench.world.blockAt(0, SignatureBench.Y, 3).isAir()).isFalse();
  }
}
