package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Bukkit fires no move event for a passenger who does not steer a living mount, so a ride must still discover the chunks
 * it reaches; where move events do fire for riders, each chunk still pays once.
 */
class DiscoveryRideTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillDiscovery discovery;
  private FakeLiving horse;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
    discovery = (SkillDiscovery) adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
    horse = platform.world().add(new FakeLiving(Id.minecraft("horse"), new Loc(platform.world(), 0.5D, 60D, 0.5D)));
    horse.addPassenger(player);
    adapt.post(new EntityMountEvent(player, horse));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aRideWithoutMoveEventsDiscoversTheChunkItReaches() {
    double before = xp();

    ride(40D);
    discovery.onTick();
    platform.scheduler().advance(2);

    assertThat(xp()).isGreaterThan(before);
  }

  @Test
  void aRideWithMoveEventsDiscoversEachChunkOnce() {
    Loc from = player.location();
    ride(40D);
    adapt.post(new PlayerMoveEvent(player, from, player.location()));
    platform.scheduler().advance(2);
    double moved = xp();
    assertThat(moved).isPositive();

    discovery.onTick();
    platform.scheduler().advance(2);

    assertThat(xp()).isEqualTo(moved);
  }

  @Test
  void aRailLoopPaysOnlyItsFirstLap() {
    FakeEntity cart = platform.world().add(new FakeEntity(Id.minecraft("minecart"), new Loc(platform.world(), 0.5D, 61D, 0.5D)));
    horse.eject();
    cart.addPassenger(player);
    adapt.post(new EntityMountEvent(player, cart));
    double before = xp();

    lap(cart);
    double firstLap = xp();
    lap(cart);
    lap(cart);

    assertThat(firstLap).isGreaterThan(before);
    assertThat(xp()).isEqualTo(firstLap);
  }

  /** Out to x 64.5 and back in minecart steps, with every move posted and the ride sampler ticking in between. */
  private void lap(FakeEntity cart) {
    for (double step : new double[] {0.4D, -0.4D}) {
      for (int i = 0; i < 160; i++) {
        Loc from = player.location();
        cart.moveTo(cart.location().add(step, 0D, 0D));
        player.moveTo(player.location().add(step, 0D, 0D));
        adapt.post(new PlayerMoveEvent(player, from, player.location()));
        if (i % 40 == 0) {
          discovery.onTick();
        }
      }
    }
    platform.scheduler().advance(2);
  }

  private void ride(double blocks) {
    horse.moveTo(horse.location().add(blocks, 0D, 0D));
    player.moveTo(player.location().add(blocks, 0D, 0D));
  }

  private double xp() {
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    line.flushXpPool(null);
    return line.getXp();
  }
}
