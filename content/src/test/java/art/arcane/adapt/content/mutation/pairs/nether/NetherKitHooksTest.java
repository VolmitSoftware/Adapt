package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.projectile.ThrownHit;
import art.arcane.adapt.api.projectile.ThrownPort;
import art.arcane.adapt.api.projectile.ThrownSpec;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class NetherKitHooksTest {
  @TempDir
  Path data;

  private NetherBench nether;
  private SkullBlast ability;

  @BeforeEach
  void start() {
    nether = new NetherBench(data, SkillPickaxes.class, "pickaxe");
    ability = nether.learn(AbilitySlot.SECOND, 1, SkullBlast.class);
  }

  @AfterEach
  void stop() {
    nether.close();
  }

  @Test
  void aConjuredSkullFliesAsAPlainSkullThatBreaksNoBlocks() {
    Loc eye = nether.bench.player.eyeLocation();

    EntityRef skull = NetherKit.conjureSkull(ability, nether.bench.player, eye, new Vec3(1D, 0D, 0D),
        new NetherKit.SkullShot(8D, 2.5D, 1, 100, (LivingRef living) -> true), null);

    assertThat(skull).isNotNull();
    assertThat(skull.type()).isEqualTo(NetherSkullToss.WITHER_SKULL);
    assertThat(NetherSkullToss.isThrownSkull(skull)).isTrue();
    assertThat(nether.bench.player.inventory().mainHand() == null || nether.bench.player.inventory().mainHand().isEmpty())
        .isTrue();
  }

  @Test
  void aConjuredRealSkullHitsTheStruckCreatureAndBlastsOnlyWhatTheFilterAllows() {
    FakeLiving struck = nether.zombie(3D, 0.5D);
    FakeLiving spared = nether.mob("villager", 4D, 0.5D);
    FakeLiving hostile = nether.zombie(4D, 1D);
    AtomicReference<ThrownSpec> spec = new AtomicReference<>();
    FakeProjectile flying = nether.skull(nether.bench.player.location(), Vec3.ZERO);
    Thrown thrown = mock(Thrown.class);
    when(thrown.entity()).thenReturn(flying);
    AdaptPorts.install(ThrownPort.class, new ThrownPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public Optional<Thrown> throwItem(EntityRef thrower, ItemRef item, Loc from, Vec3 velocity, ThrownSpec given) {
        spec.set(given);
        return Optional.of(thrown);
      }
    });
    try {
      AtomicReference<NetherSkullToss.Impact> impact = new AtomicReference<>();
      EntityRef skull = NetherKit.conjureSkull(ability, nether.bench.player, nether.bench.player.eyeLocation(),
          new Vec3(1D, 0D, 0D), new NetherKit.SkullShot(10D, 3D, 2, 60,
              (LivingRef living) -> living.type().equals(Id.minecraft("zombie"))), impact::set);
      spec.get().onHit().accept(new ThrownHit(thrown, struck, null, struck.location(), Vec3.ZERO));

      assertThat(skull).isSameAs(flying);
      assertThat(struck.damageTaken()).isCloseTo(10D, within(1.0E-9D));
      assertThat(struck.effect(Id.minecraft("wither")).amplifier()).isEqualTo(2);
      assertThat(hostile.damageTaken()).isGreaterThan(0D);
      assertThat(spared.damageTaken()).isZero();
      assertThat(impact.get()).isNotNull();
      assertThat(impact.get().entity()).isSameAs(struck);
    } finally {
      AdaptPorts.uninstall(ThrownPort.class);
    }
  }

  @Test
  void aSearFieldBurnsCreaturesInsideForItsTicksOnly() {
    FakeLiving inside = nether.zombie(3D, 0.5D);
    FakeLiving outside = nether.zombie(12D, 0.5D);

    NetherKit.SearField field = NetherKit.searField(ability, nether.bench.player, "test",
        new NetherKit.Disc(inside.location(), 2D), 4D, 40, 20, (LivingRef living) -> true);
    nether.bench.advance(100);

    assertThat(inside.damageTaken()).isCloseTo(8D, within(1.0E-9D));
    assertThat(outside.damageTaken()).isZero();
    assertThat(field.live()).isFalse();
  }

  @Test
  void aNewFieldInTheSameSlotPutsOutTheOld() {
    FakeLiving zombie = nether.zombie(3D, 0.5D);
    NetherKit.SearField first = NetherKit.searField(ability, nether.bench.player, "slot",
        new NetherKit.Disc(zombie.location(), 2D), 4D, 200, 20, (LivingRef living) -> true);

    NetherKit.SearField second = NetherKit.searField(ability, nether.bench.player, "slot",
        new NetherKit.Line(zombie.location().add(-2D, 0D, 0D), zombie.location().add(2D, 0D, 0D), 1D), 2D, 20, 20,
        (LivingRef living) -> true);
    nether.bench.advance(20);

    assertThat(first.live()).isFalse();
    assertThat(second.live()).isTrue();
    assertThat(zombie.damageTaken()).isCloseTo(2D, within(1.0E-9D));
  }

  @Test
  void aCreatureInTwoFieldsTakesOnlyTheStrongest() {
    FakeLiving zombie = nether.zombie(3D, 0.5D);
    NetherKit.searField(ability, nether.bench.player, "strong", new NetherKit.Chain(List.of(zombie.location()), 1D), 6D,
        20, 20, (LivingRef living) -> true);
    NetherKit.searField(ability, nether.bench.player, "weak", new NetherKit.Disc(zombie.location(), 2D), 2D, 20, 20,
        (LivingRef living) -> true);

    nether.bench.advance(20);

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-9D));
  }

  @Test
  void aBlastFallsOffPushesAndSearsOnlyWhatTheFilterAllows() {
    FakeLiving zombie = nether.zombie(4.5D, 0.5D);
    FakeLiving villager = nether.mob("villager", 3.5D, 0.5D);
    Loc at = new Loc(nether.bench.world, 2.5D, SignatureBench.Y, 0.5D);

    List<LivingRef> hit = NetherKit.blast(ability, nether.bench.player, at, 4D, 10D, 0.5D, 40, 0.8D, 0.5D,
        (LivingRef living) -> living.type().equals(Id.minecraft("zombie")));

    assertThat(hit).containsExactly(zombie);
    assertThat(zombie.damageTaken()).isCloseTo(7.5D, within(1.0E-9D));
    assertThat(zombie.velocity().x()).isGreaterThan(0D);
    assertThat(NetherBurn.state(zombie)).isNotNull();
    assertThat(villager.damageTaken()).isZero();
    assertThat(nether.bench.player.damageTaken()).isZero();
  }

  @Test
  void aBlastGivesAPlayerItsShareWithNoPushOrSear() {
    FakePlayer other = nether.bench.platform.player("Other", 2.5D, SignatureBench.Y, 0.5D);
    Loc at = new Loc(nether.bench.world, 2.5D, SignatureBench.Y, 0.5D);

    NetherKit.blast(ability, nether.bench.player, at, 4D, 10D, 0.5D, 40, 0.8D, 0.5D, (LivingRef living) -> true);

    assertThat(other.damageTaken()).isLessThanOrEqualTo(5D);
    assertThat(other.velocity()).isEqualTo(Vec3.ZERO);
    assertThat(NetherBurn.state(other)).isNull();
  }

  @Test
  void aBoreClearsWithoutDropsAndSkipsOresAndBlocksTouchingLava() {
    BlockRef first = netherrack(3);
    BlockRef ore = place(4, "nether_gold_ore");
    BlockRef wet = netherrack(5);
    nether.bench.world.set(new BlockPos(5, SignatureBench.Y + 1, 0), FakeBlockState.of("lava"));
    BlockRef last = netherrack(6);
    List<BlockRef> skipped = new ArrayList<>();

    NetherKit.BoreJob job = NetherKit.bore(ability, nether.bench.player, List.of(first, ore, wet, last),
        (BlockRef cell) -> true, null, 1, skipped::add);
    nether.bench.advance(2);

    assertThat(job.live()).isFalse();
    assertThat(job.cleared()).containsExactly(first, last);
    assertThat(first.isAir()).isTrue();
    assertThat(last.isAir()).isTrue();
    assertThat(ore.type()).isEqualTo(Id.minecraft("nether_gold_ore"));
    assertThat(skipped).containsExactly(ore, wet);
    assertThat(nether.bench.world.entitiesIn(new Box(0D, 50D, -5D, 10D, 70D, 5D),
        (EntityRef entity) -> entity instanceof ItemEntityRef)).isEmpty();
  }

  @Test
  void aBoreStopsBeforeItsToolBreaks() {
    FakeItem pick = FakeItem.tool("diamond_pickaxe", 3);
    nether.bench.player.holding(pick);
    List<BlockRef> cells = List.of(netherrack(3), netherrack(4), netherrack(5), netherrack(6));

    NetherKit.BoreJob job = NetherKit.bore(ability, nether.bench.player, cells, (BlockRef cell) -> true, pick, 1,
        (BlockRef cell) -> {
        });
    nether.bench.advance(2);

    assertThat(job.cleared()).hasSize(2);
    assertThat(pick.damage()).isEqualTo(2);
    assertThat(nether.bench.player.inventory().mainHand().damage()).isEqualTo(2);
    assertThat(cells.get(2).isAir()).isFalse();
  }

  @Test
  void aStrandedPetIsBroughtToGroundBesideItsOwner() {
    floor();
    NetherMob wolf = strandedWolf();

    boolean moved = NetherKit.lavaFollow(ability, nether.bench.player, wolf, 3D);

    assertThat(moved).isTrue();
    assertThat(wolf.location().distance(nether.bench.player.location())).isLessThanOrEqualTo(3D);
  }

  @Test
  void aStrandedPetIsNeverPutInsideItsOwner() {
    floor();
    NetherMob wolf = strandedWolf();

    assertThat(NetherKit.lavaFollow(ability, nether.bench.player, wolf, 3D)).isTrue();

    Loc owner = nether.bench.player.location();
    assertThat(Math.hypot(wolf.location().x() - owner.x(), wolf.location().z() - owner.z()))
        .isGreaterThanOrEqualTo((wolf.width() + nether.bench.player.width()) * 0.5D);
  }

  @Test
  void aSittingPetOrAStrangersMobStaysPut() {
    floor();
    NetherMob sitting = strandedWolf();
    nether.bench.platform.host().animals().setSitting(sitting, true);
    NetherMob stranger = strandedWolf();
    stranger.setTameOwner(UUID.randomUUID());
    Loc before = stranger.location();

    assertThat(NetherKit.lavaFollow(ability, nether.bench.player, sitting, 3D)).isFalse();
    assertThat(NetherKit.lavaFollow(ability, nether.bench.player, stranger, 3D)).isFalse();
    assertThat(stranger.location()).isEqualTo(before);
  }

  private NetherMob strandedWolf() {
    NetherMob wolf = nether.bench.world.add(spy(new NetherMob(Id.minecraft("wolf"),
        new Loc(nether.bench.world, 20.5D, SignatureBench.Y, 0.5D))));
    doReturn(false).when(wolf).pathTo(any(Loc.class), anyDouble());
    wolf.trait(EntityTrait.TAMEABLE);
    wolf.setTameOwner(nether.bench.player.uuid());
    return wolf;
  }

  private void floor() {
    for (int x = -3; x <= 3; x++) {
      for (int z = -3; z <= 3; z++) {
        nether.bench.world.set(new BlockPos(x, SignatureBench.Y - 1, z), FakeBlockState.of("stone"));
      }
    }
  }

  private BlockRef netherrack(int x) {
    return place(x, "netherrack");
  }

  private BlockRef place(int x, String type) {
    BlockPos pos = new BlockPos(x, SignatureBench.Y, 0);
    nether.bench.world.set(pos, FakeBlockState.of(type));
    return nether.bench.world.blockAt(pos);
  }

  @Test
  void aSearFieldSkipsWhatTheFilterRefuses() {
    FakeLiving zombie = nether.zombie(3D, 0.5D);

    NetherKit.searField(ability, nether.bench.player, "filtered", new NetherKit.Disc(zombie.location(), 2D), 4D, 20, 20,
        (LivingRef living) -> false);
    nether.bench.advance(20);

    assertThat(zombie.damageTaken()).isZero();
  }
}
