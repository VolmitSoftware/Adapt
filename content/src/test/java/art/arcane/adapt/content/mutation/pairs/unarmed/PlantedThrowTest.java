package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillUnarmed;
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

/** Unarmed leading Excavation, second ability: Planted Throw roots a mob in soft ground. */
class PlantedThrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillExcavation.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private PlantedThrow learn(int level) {
    bench.ability("unarmed", "excavation", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "excavation", AbilitySlot.SECOND, PlantedThrow.class);
  }

  private void throwOnto(String ground) {
    bench.world.set(new BlockPos(0, SignatureBench.Y - 1, 2), FakeBlockState.of(ground));
    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.4D, 0D), false);
    moves.fly(zombie, new Vec3(0D, -0.2D, 0D), true);
  }

  @Test
  void aMobThrownOntoDirtIsRootedForASecondAtTheFirstLevel() {
    learn(1);

    throwOnto("dirt");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(20);
  }

  @Test
  void theTopLevelRootsItForTwoSeconds() {
    learn(3);

    throwOnto("sand");

    assertThat(zombie.effect(Id.minecraft("slowness")).durationTicks()).isEqualTo(40);
  }

  @Test
  void stoneDoesNotHoldIt() {
    learn(3);

    throwOnto("stone");

    assertThat(zombie.hasEffect(Id.minecraft("slowness"))).isFalse();
  }
}
