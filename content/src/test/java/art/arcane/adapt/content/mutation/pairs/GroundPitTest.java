package art.arcane.adapt.content.mutation.pairs;

import art.arcane.adapt.api.event.EventSubscription;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GroundPitTest {
  private static final int Y = TemporaryTerrainTest.Y;
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;
  private TemporaryTerrain terrain;
  private final List<EventSubscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillArchitect.class, SkillChronos.class));
    bench.ability("architect", "chronos", AbilitySlot.FIRST, 1);
    TemporaryTerrain.register(TemporaryTerrainTest.registrar(subscriptions));
    terrain = new TemporaryTerrain(TemporaryTerrainTest.owner(bench), "ground-pit-test");
    for (int x = 0; x <= 8; x++) {
      for (int z = -3; z <= 3; z++) {
        for (int y = Y - 5; y < Y; y++) {
          bench.world.set(new BlockPos(x, y, z), FakeBlockState.of("stone"));
        }
      }
    }
  }

  @AfterEach
  void stop() {
    terrain.stop();
    for (EventSubscription subscription : subscriptions) {
      subscription.unsubscribe();
    }
    bench.close();
  }

  @Test
  void aPitOpensUnderAZombieHoldsItThenClosesAndLiftsItOut() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);

    TemporaryTerrain.Lease lease = GroundPit.open(terrain, bench.player, zombie, 1, 2, 20);

    assertThat(lease).isNotNull();
    assertThat(lease.cells()).hasSize(2);
    assertThat(bench.world.blockAt(4, Y - 1, 0).isAir()).isTrue();
    assertThat(bench.world.blockAt(4, Y - 2, 0).isAir()).isTrue();
    assertThat(zombie.location().y()).isEqualTo(Y - 2D);

    bench.advance(21);

    assertThat(bench.world.blockAt(4, Y - 1, 0).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(4, Y - 2, 0).type()).isEqualTo(STONE);
    assertThat(zombie.location().y()).isGreaterThanOrEqualTo(Y);
  }

  @Test
  void noPitOpensBesideWater() {
    FakeLiving zombie = MutationKit.zombie(bench.world, 4.5D, Y, 0.5D);
    bench.world.set(new BlockPos(5, Y - 2, 0), FakeBlockState.of("water"));

    assertThat(GroundPit.open(terrain, bench.player, zombie, 1, 2, 20)).isNull();
    assertThat(bench.world.blockAt(4, Y - 1, 0).type()).isEqualTo(STONE);
  }

  @Test
  void noPitOpensUnderABoss() {
    FakeLiving warden = bench.world.add(new FakeLiving(Id.minecraft("warden"), new Loc(bench.world, 4.5D, Y, 0.5D)));
    warden.trait(EntityTrait.MONSTER);

    assertThat(GroundPit.open(terrain, bench.player, warden, 1, 2, 20)).isNull();
    assertThat(bench.world.blockAt(4, Y - 1, 0).type()).isEqualTo(STONE);
  }

  @Test
  void noPitOpensUnderAPlayer() {
    assertThat(GroundPit.open(terrain, bench.player, bench.platform.player("Other", 4.5D, Y, 0.5D), 1, 2, 20))
        .isNull();
  }
}
