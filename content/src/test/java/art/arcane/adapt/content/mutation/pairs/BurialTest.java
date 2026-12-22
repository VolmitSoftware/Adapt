package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class BurialTest {
  private static final int Y = TemporaryTerrainTest.Y;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<EventSubscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    Burial.register(TemporaryTerrainTest.registrar(subscriptions));
    for (int x = 0; x <= 8; x++) {
      for (int y = Y - 4; y < Y; y++) {
        bench.world.set(new BlockPos(x, y, 0), FakeBlockState.of("stone"));
      }
    }
  }

  @AfterEach
  void stop() {
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    bench.close();
  }

  @Test
  void aBuriedZombieComesBackToTheSameSpotAndTheBlocksStay() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);
    AtomicInteger released = new AtomicInteger();

    assertThat(Burial.bury(zombie, 2D, 20, bench.player, released::incrementAndGet)).isTrue();

    assertThat(Burial.buried(zombie)).isTrue();
    assertThat(zombie.location().y()).isEqualTo(Y - 2D);
    assertThat(zombie.hasGravity()).isFalse();
    assertThat(bench.world.blockAt(4, Y - 1, 0).type()).isEqualTo(Id.minecraft("stone"));
    bench.advance(21);

    assertThat(Burial.buried(zombie)).isFalse();
    assertThat(zombie.location().x()).isEqualTo(4.5D);
    assertThat(zombie.location().y()).isEqualTo((double) Y);
    assertThat(zombie.hasGravity()).isTrue();
    assertThat(released.get()).isEqualTo(1);
  }

  @Test
  void suffocationAndPlacingIntoTheReservedCellsAreCancelled() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);
    Burial.bury(zombie, 2D, 40, bench.player, () -> {
    });

    EntityDamageEvent choke = bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.SUFFOCATION,
        Id.minecraft("in_wall"), 1D, (double base) -> base));
    BlockRef feet = bench.world.blockAt(4, Y, 0);
    BlockPlaceEvent placed = bench.adapt.post(new BlockPlaceEvent(bench.player, feet, FakeBlockState.of("air"),
        bench.world.blockAt(4, Y - 1, 0), new FakeItem(Id.minecraft("stone"), 1), Hand.MAIN_HAND));
    BlockPlaceEvent elsewhere = bench.adapt.post(new BlockPlaceEvent(bench.player, bench.world.blockAt(6, Y, 0),
        FakeBlockState.of("air"), bench.world.blockAt(6, Y - 1, 0), new FakeItem(Id.minecraft("stone"), 1), Hand.MAIN_HAND));

    assertThat(choke.isCancelled()).isTrue();
    assertThat(placed.isCancelled()).isTrue();
    assertThat(elsewhere.isCancelled()).isFalse();
    assertThat(Burial.release(zombie.uuid())).isTrue();
    assertThat(Burial.release(zombie.uuid())).isFalse();
  }

  @Test
  void aLethalHitBringsTheMobUpFirst() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);
    zombie.setHealth(4D);
    Burial.bury(zombie, 2D, 40, bench.player, () -> {
    });

    bench.adapt.post(new EntityDamageEvent(zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 10D,
        (double base) -> base));

    assertThat(Burial.buried(zombie)).isFalse();
    assertThat(zombie.location().y()).isEqualTo((double) Y);
  }

  @Test
  void playersAndBossesAreNeverBuried() {
    FakeLiving warden = bench.world.add(new FakeLiving(Id.minecraft("warden"), new Loc(bench.world, 4.5D, Y, 0.5D)));
    warden.trait(EntityTrait.MONSTER);

    assertThat(Burial.bury(bench.platform.player("Other", 4.5D, Y, 0.5D), 2D, 20, bench.player, () -> {
    })).isFalse();
    assertThat(Burial.bury(warden, 2D, 20, bench.player, () -> {
    })).isFalse();
  }

  @Test
  void aMobLeftBuriedByACrashIsDugOutWhenItsEntitiesLoad() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y - 2D, 0.5D);
    zombie.data().set(DataKey.adapt("burial_origin", DataCodecs.STRING), "4.5," + Y + ".0,0.5,0.0,0.0,true");
    zombie.setGravity(false);

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.LOAD,
        List.<EntityRef>of(zombie)));

    assertThat(zombie.location().y()).isEqualTo((double) Y);
    assertThat(zombie.hasGravity()).isTrue();
    assertThat(zombie.data().get(DataKey.adapt("burial_origin", DataCodecs.STRING))).isNull();
  }

  @Test
  void anUnloadingBuriedMobIsReleased() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);
    Burial.bury(zombie, 2D, 400, bench.player, () -> {
    });

    bench.adapt.post(new ChunkEntitiesEvent(bench.world, new ChunkPos(0, 0), ChunkEntitiesEvent.Phase.UNLOAD,
        List.<EntityRef>of(zombie)));

    assertThat(Burial.buried(zombie)).isFalse();
    assertThat(zombie.location().y()).isEqualTo((double) Y);
  }
}
