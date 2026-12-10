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
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.mockito.invocation.InvocationOnMock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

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
  void aThrownBoltThatHitsAMobThenTheGroundSpendsItsOneBlockOnce() {
    rig.learn(AbilitySlot.FIRST, 3, MasonryBolt.class);
    rig.bench.player.inventory().setOffHand(FakeItem.of("stone"));
    rig.block(0, SignatureBench.Y - 1, 5, "dirt");
    FakeLiving zombie = rig.zombie(0.5D, SignatureBench.Y, 3.5D);
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    AtomicBoolean removed = new AtomicBoolean();
    Thrown bolt = mock(Thrown.class);
    doAnswer((InvocationOnMock call) -> {
      removed.set(true);
      return null;
    }).when(bolt).remove();
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwBlock(EntityRef thrower, BlockStateRef state, Loc from, Vec3 velocity, ThrownSpec thrown) {
        spec.set(thrown);
        return Optional.of(bolt);
      }
    });
    try {
      shoot(1F);
      Vec3 forward = new Vec3(0D, 0D, 1D);
      spec.get().onHit().accept(new ThrownHit(bolt, zombie, null, new Loc(rig.bench.world, 0.5D, SignatureBench.Y + 1D, 3.2D), forward));
      if (!removed.get()) {
        spec.get().onHit().accept(new ThrownHit(bolt, null, rig.bench.world.blockAt(0, SignatureBench.Y - 1, 5),
            new Loc(rig.bench.world, 0.5D, SignatureBench.Y, 5.5D), forward));
      }

      assertThat(removed).isTrue();
      assertThat(spec.get().keeps()).isNotNull();
      assertThat(stonesPlaced() + stonesDropped()).isEqualTo(1);
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
  }

  @Test
  void aWeakDrawShootsAnArrow() {
    rig.learn(AbilitySlot.FIRST, 3, MasonryBolt.class);
    rig.bench.player.inventory().setOffHand(FakeItem.of("stone"));

    assertThat(shoot(0.4F).isCancelled()).isFalse();
  }

  private int stonesPlaced() {
    int stones = 0;
    for (int x = -2; x <= 2; x++) {
      for (int y = SignatureBench.Y - 1; y <= SignatureBench.Y + 3; y++) {
        for (int z = -1; z <= 8; z++) {
          if (rig.bench.world.blockAt(x, y, z).type().equals(Id.minecraft("stone"))) {
            stones++;
          }
        }
      }
    }
    return stones;
  }

  private int stonesDropped() {
    int stones = 0;
    for (FakeItemEntity item : rig.bench.world.items()) {
      if (item.item().type().equals(Id.minecraft("stone"))) {
        stones += item.item().amount();
      }
    }
    return stones;
  }

  private EntityShootBowEvent shoot(float force) {
    FakeProjectile arrow = rig.bench.world.add(new FakeProjectile(Id.minecraft("arrow"), rig.bench.player.eyeLocation()));
    arrow.setVelocity(new Vec3(0D, 0D, 2D));
    return rig.bench.adapt.post(new EntityShootBowEvent(rig.bench.player, FakeItem.of("bow"), FakeItem.of("arrow"), arrow, null, force, true));
  }
}
