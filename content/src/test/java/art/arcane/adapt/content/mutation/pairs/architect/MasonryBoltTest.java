package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.testkit.FakeProjectile;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Architect leading Ranged, first ability: Masonry Bolt fires the off-hand block and places it. */
class MasonryBoltTest {
  @TempDir
  Path data;

  private ArchitectRig rig;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "ranged", SkillRanged.class);
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  @Test
  void aFullDrawFiresTheBlockAndItIsPlacedWhereItLands() {
    rig.learn(AbilitySlot.FIRST, 1, MasonryBolt.class);
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(2);
    rig.bench.player.inventory().setOffHand(stone);
    EntityShootBowEvent shot = shoot(1F);
    BlockRef wall = rig.block(0, SignatureBench.Y, 6, "dirt");

    rig.bench.adapt.post(new ProjectileHitEvent(rig.balls().getFirst(), null, wall, BlockFace.NORTH));

    assertThat(shot.isCancelled()).isTrue();
    assertThat(rig.bench.player.inventory().offHand().amount()).isEqualTo(1);
    assertThat(rig.bench.world.blockAt(0, SignatureBench.Y, 5).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void aWeakDrawShootsAnArrow() {
    rig.learn(AbilitySlot.FIRST, 3, MasonryBolt.class);
    rig.bench.player.inventory().setOffHand(FakeItem.of("stone"));

    assertThat(shoot(0.4F).isCancelled()).isFalse();
  }

  private EntityShootBowEvent shoot(float force) {
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), rig.bench.player.eyeLocation()));
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    return rig.bench.adapt.post(new EntityShootBowEvent(rig.bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow, null, force, true));
  }
}
