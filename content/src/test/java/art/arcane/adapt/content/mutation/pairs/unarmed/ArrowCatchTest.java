package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Unarmed leading Ranged, second ability: Arrow Catch punches an arrow out of the air. */
class ArrowCatchTest {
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

  private ArrowCatch learn(int level) {
    bench.ability("unarmed", "ranged", AbilitySlot.SECOND, level);
    return bench.handler("unarmed", "ranged", AbilitySlot.SECOND, ArrowCatch.class);
  }

  private FakeProjectile arrow() {
    FakeProjectile arrow = bench.world.add(new FakeProjectile(Id.minecraft("arrow"),
        new Loc(bench.world, 0.5D, SignatureBench.Y + 1.6D, 2.5D)));
    arrow.setVelocity(new Vec3(0D, 0D, -1D));
    return arrow;
  }

  @Test
  void aTimedPunchCatchesTheIncomingArrow() {
    learn(1);
    FakeProjectile arrow = arrow();

    moves.swing();

    assertThat(arrow.isValid()).isFalse();
    assertThat(bench.player.inventory().contains(Id.minecraft("arrow"), 1)).isTrue();
  }

  @Test
  void theCatchThenRestsForItsCooldown() {
    learn(3);
    arrow();
    moves.swing();
    FakeProjectile second = arrow();

    moves.swing();

    assertThat(second.isValid()).isTrue();
  }

  @Test
  void anUnpaidOrCopiedShotCannotBeCaughtForAmmo() {
    learn(3);
    FakeProjectile free = arrow();
    free.setShooter(bench.player);
    free.setPickupRule(ArrowPickup.CREATIVE_ONLY);
    FakeProjectile copy = arrow();
    RangedProjectiles.markCopy(copy);

    moves.swing();

    assertThat(free.isValid()).isTrue();
    assertThat(copy.isValid()).isTrue();
    assertThat(bench.count(Id.minecraft("arrow"))).isZero();
  }

  @Test
  void anArrowFlyingAwayIsNotCaught() {
    learn(3);
    FakeProjectile arrow = arrow();
    arrow.setVelocity(new Vec3(0D, 0D, 1D));

    moves.swing();

    assertThat(arrow.isValid()).isTrue();
  }
}
