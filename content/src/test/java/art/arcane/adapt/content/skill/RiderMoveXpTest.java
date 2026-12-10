package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.event.entity.EntityMountEvent;
import art.arcane.adapt.platform.event.player.PlayerInput;
import art.arcane.adapt.platform.event.player.PlayerInputEvent;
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

/** Every platform posts moves for riders, and the movement skills pay only for travel on foot or swimming. */
class RiderMoveXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class, SkillSeaborne.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMinecartRidePaysNoAgility() {
    FakeEntity cart = mount(new FakeEntity(Id.minecraft("minecart"), player.location()));

    travel(cart, 3, 1100L);

    assertThat(xp("agility")).isZero();
    assertThat(profile.getData().getStat("move")).isZero();
  }

  @Test
  void theSameTravelOnFootPaysAgility() {
    travel(null, 3, 1100L);

    assertThat(xp("agility")).isPositive();
  }

  @Test
  void aWadingHorseRidePaysNoSwimming() {
    FakeLiving horse = mount(new FakeLiving(Id.minecraft("horse"), player.location()));
    player.setInWater(true);
    player.setSwimming(true);
    player.setRemainingAir(200);
    holdForward();

    travel(horse, 2, 2300L);

    assertThat(xp("seaborne")).isZero();
  }

  @Test
  void theSameSwimPaysSeaborne() {
    player.setInWater(true);
    player.setSwimming(true);
    player.setRemainingAir(200);
    holdForward();

    travel(null, 2, 2300L);

    assertThat(xp("seaborne")).isPositive();
  }

  private void holdForward() {
    adapt.post(new PlayerInputEvent(player, new PlayerInput(true, false, false, false, false, false, false)));
  }

  private <E extends FakeEntity> E mount(E vehicle) {
    platform.world().add(vehicle);
    vehicle.addPassenger(player);
    adapt.post(new EntityMountEvent(player, vehicle));
    return vehicle;
  }

  /** Rounds of twenty 0.3 block moves, each round followed by a wait long enough for the skill's pulse. */
  private void travel(FakeEntity vehicle, int rounds, long pulseMillis) {
    for (int round = 0; round < rounds; round++) {
      for (int step = 0; step < 20; step++) {
        Loc from = player.location();
        if (vehicle != null) {
          vehicle.moveTo(vehicle.location().add(0.3D, 0D, 0D));
        }
        player.moveTo(from.add(0.3D, 0D, 0D));
        adapt.post(new PlayerMoveEvent(player, from, player.location()));
      }
      long due = System.currentTimeMillis() + pulseMillis;
      adapt.awaitTicks(() -> System.currentTimeMillis() >= due, 5_000L);
    }
  }

  private double xp(String skill) {
    PlayerSkillLine line = profile.getData().getSkillLine(skill);
    line.flushXpPool(null);
    return line.getXp();
  }
}
