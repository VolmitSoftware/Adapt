package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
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

/** Unarmed leading Ranged, first ability: Living Arrow throws a mob like an arrow. */
class LivingArrowTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillRanged.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private LivingArrow learn(int level) {
    bench.ability("unarmed", "ranged", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "ranged", AbilitySlot.FIRST, LivingArrow.class);
  }

  @Test
  void aThrownMobPiercesOneCreatureInItsWayAtTheFirstLevel() {
    learn(1);
    FakeLiving first = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);

    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.2D, 1D), false);
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.2D));
    moves.fly(zombie, new Vec3(0D, 0.1D, 1D), false);

    assertThat(first.damageTaken()).isCloseTo(4D, within(1.0E-9D));
  }

  @Test
  void aFastThrowPiercesWhatItFlewPastSinceTheLastTick() {
    learn(1);
    FakeLiving first = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 4.5D);
    FakeLiving aside = MutationKit.zombie(bench.world, 3.5D, SignatureBench.Y, 4.5D);

    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.2D, 2.5D), false);
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y + 0.6D, 6.2D));
    moves.fly(zombie, new Vec3(0D, 0D, 2.5D), false);

    assertThat(first.damageTaken()).isCloseTo(4D, within(1.0E-9D));
    assertThat(aside.damageTaken()).isZero();
  }

  @Test
  void theTopLevelBouncesOffAWall() {
    learn(3);
    bench.world.set(new BlockPos(0, SignatureBench.Y, 4), FakeBlockState.of("stone"));
    bench.world.set(new BlockPos(0, SignatureBench.Y + 1, 4), FakeBlockState.of("stone"));

    moves.hurl(zombie);
    moves.fly(zombie, new Vec3(0D, 0.2D, 1D), false);
    zombie.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 3.2D));
    moves.fly(zombie, new Vec3(0D, 0.1D, 1D), false);

    assertThat(zombie.velocity().z()).isNegative();
  }

  @Test
  void withoutSeismicThrowNothingFlies() {
    learn(3);
    FakeLiving first = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 3.5D);

    bench.player.setSneaking(true);
    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.kit.hit(bench.player, zombie, 1D, false);
    bench.advance(3);

    assertThat(first.damageTaken()).isZero();
  }

  @Test
  void aBounceMirrorsOffTheStruckFaceAtTheImpactSpeed() {
    Vec3 out = LivingArrow.mirror(new Vec3(1.0D, 0.0D, 0.5D),
        new Vec3(-1.0D, 0.0D, 0.0D), 0.5D);
    assertThat(out.x()).isEqualTo(-1.0D);
    assertThat(out.z()).isEqualTo(0.5D);
    assertThat(out.y()).isEqualTo(0.2D);

    Vec3 slow = LivingArrow.mirror(new Vec3(0.1D, 0.0D, 0.0D),
        new Vec3(-1.0D, 0.0D, 0.0D), 0.8D);
    assertThat(slow.x()).isCloseTo(-0.8D, within(1.0E-9D));
  }
}
