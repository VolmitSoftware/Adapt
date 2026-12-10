package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Ridden distance counts without rider moves, which Bukkit never fires for a passenger of a living mount they do not
 * steer, and counts once where rider moves come at the mod loaders' or Bukkit's cadence.
 */
class TamingMountedTacticsRideDistanceTest {
  private static final String DISTANCE = "taming.mounted-tactics.distance";

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private TamingMountedTactics tactics;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof TamingMountedTactics found) {
        tactics = found;
        profile.getData().getSkillLine("taming").setAdaptation(adaptation, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aBoatRideCountsWithoutRiderMoveEvents() {
    FakeEntity boat = mount(world.add(new FakeEntity(Id.minecraft("oak_boat"), new Loc(world, 0.5D, 61D, 0.5D))));

    ride(boat, 5D);
    sampleRide();

    assertThat(profile.getData().getStat(DISTANCE)).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aHorseRideCountsWithoutRiderMoveEvents() {
    FakeLiving horse = mount(world.add(new FakeLiving(Id.minecraft("horse"), new Loc(world, 0.5D, 61D, 0.5D))));

    ride(horse, 5D);
    sampleRide();

    assertThat(profile.getData().getStat(DISTANCE)).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aRideWithRiderMoveEventsCountsOnce() {
    FakeEntity boat = mount(world.add(new FakeEntity(Id.minecraft("oak_boat"), new Loc(world, 0.5D, 61D, 0.5D))));
    Loc from = player.location();

    ride(boat, 5D);
    adapt.post(new PlayerMoveEvent(player, from, player.location()));
    sampleRide();

    assertThat(profile.getData().getStat(DISTANCE)).isCloseTo(5D, within(1.0E-9D));
  }

  @Test
  void aRideCountsOnceWhenMovesAtEitherCadenceAndTheSamplerAllSeeIt() {
    FakeEntity boat = mount(world.add(new FakeEntity(Id.minecraft("oak_boat"), new Loc(world, 0.5D, 61D, 0.5D))));
    Loc posted = player.location();
    for (int step = 0; step < 10; step++) {
      ride(boat, 0.25D);
      adapt.post(new PlayerMoveEvent(player, posted, player.location()));
      posted = player.location();
    }
    sampleRide();
    for (int step = 1; step <= 12; step++) {
      ride(boat, 0.25D);
      if (step % 3 == 0) {
        adapt.post(new PlayerMoveEvent(player, posted, player.location()));
        posted = player.location();
      }
    }
    ride(boat, 0.5D);
    sampleRide();

    assertThat(profile.getData().getStat(DISTANCE)).isCloseTo(6D, within(1.0E-9D));
  }

  /** Ticks once after the ride sampler's 500 ms gap has passed in real time. */
  private void sampleRide() {
    try {
      Thread.sleep(600L);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new AssertionError("Interrupted while waiting", interrupted);
    }
    tactics.onTick();
    platform.scheduler().advance(1);
  }

  private <E extends FakeEntity> E mount(E vehicle) {
    vehicle.addPassenger(player);
    adapt.post(new EntityMountEvent(player, vehicle));
    platform.scheduler().advance(1);
    return vehicle;
  }

  private void ride(EntityRef vehicle, double blocks) {
    ((FakeEntity) vehicle).moveTo(vehicle.location().add(blocks, 0D, 0D));
    player.moveTo(player.location().add(blocks, 0D, 0D));
  }
}
