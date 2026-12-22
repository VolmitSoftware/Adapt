package art.arcane.adapt.bukkit.event;

import art.arcane.adapt.platform.AdaptScheduler;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.AdaptEventBus;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Loc;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Boat;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RiderMovesTest {
  private final List<Throwable> failures = new ArrayList<>();
  private final AdaptEventBus bus = new AdaptEventBus((owner, event, error) -> failures.add(error));
  private final AtomicLong tick = new AtomicLong(100L);
  private final List<Runnable> scheduled = new ArrayList<>();
  private final AdaptScheduler scheduler = mock(AdaptScheduler.class);
  private final World world = mock(World.class);
  private final Minecart cart = mock(Minecart.class);
  private final Player rider = mock(Player.class);
  private final List<PlayerMoveEvent> seen = new ArrayList<>();
  private GapRefs refs;
  private RiderMoves translation;

  @BeforeEach
  void setUp() {
    refs = new GapRefs();
    translation = new RiderMoves(() -> scheduler, tick::get);
    when(scheduler.owns(any(EntityRef.class))).thenReturn(true);
    when(scheduler.runEntity(any(EntityRef.class), any(Runnable.class), anyLong())).thenAnswer(call -> scheduled.add(call.getArgument(1)));
    when(cart.getUniqueId()).thenReturn(UUID.randomUUID());
    when(cart.isEmpty()).thenReturn(false);
    when(cart.getPassengers()).thenReturn(List.of(rider));
    bus.register(this, PlayerMoveEvent.class, EventPriority.NORMAL, false, seen::add);
  }

  @AfterEach
  void tearDown() {
    refs.close();
    assertThat(failures).isEmpty();
  }

  @Test
  void vehicleMovesAreTranslatedIntoPlayerMovesAndVehicleMoves() {
    assertThat(BukkitTranslations.all())
        .filteredOn(candidate -> candidate.nativeType() == VehicleMoveEvent.class)
        .singleElement()
        .satisfies(candidate -> assertThat(candidate.posted())
            .containsExactly(PlayerMoveEvent.class, art.arcane.adapt.platform.event.entity.VehicleMoveEvent.class));
  }

  @Test
  void everyVehicleMovePostsTheCoreVehicleMoveWithBothEnds() {
    Boat empty = mock(Boat.class);
    when(empty.isEmpty()).thenReturn(true);
    List<art.arcane.adapt.platform.event.entity.VehicleMoveEvent> moves = new ArrayList<>();
    bus.register(this, art.arcane.adapt.platform.event.entity.VehicleMoveEvent.class, EventPriority.NORMAL, moves::add);

    translation.bridge(moved(empty, 1, 2), this::post);

    assertThat(moves).singleElement().satisfies(move -> {
      assertThat(move.vehicle()).isSameAs(refs.wrap(empty, EntityRef.class));
      assertThat(move.from().x()).isEqualTo(1D);
      assertThat(move.to().x()).isEqualTo(2D);
    });
    assertThat(seen).isEmpty();
  }

  @Test
  void vehicleWithoutAPlayerAboardPostsNothing() {
    Boat empty = mock(Boat.class);
    when(empty.isEmpty()).thenReturn(true);
    Minecart mobRidden = mock(Minecart.class);
    when(mobRidden.getPassengers()).thenReturn(List.<Entity>of(mock(Zombie.class)));

    assertThat(translation.alsoTarget(moved(empty, 0, 1))).isNull();
    verify(empty, never()).getPassengers();
    translation.bridge(moved(mobRidden, 0, 1), this::post);
    translation.bridge(moved(mobRidden, 1, 2), this::post);

    assertThat(seen).isEmpty();
  }

  @Test
  void aBoatsSteeringPlayerIsLeftToBukkitsOwnMoveAndTheOtherSeatIsPosted() {
    Boat boat = mock(Boat.class);
    Player steering = mock(Player.class);
    when(boat.getUniqueId()).thenReturn(UUID.randomUUID());
    when(boat.getPassengers()).thenReturn(List.<Entity>of(steering, rider));
    when(steering.getLocation()).thenReturn(new Location(world, 0, 65, 0));
    standAt(0);
    translation.bridge(moved(boat, 0, 1), this::post);
    when(steering.getLocation()).thenReturn(new Location(world, 1, 65, 0));
    standAt(1);
    tick.incrementAndGet();
    translation.bridge(moved(boat, 1, 2), this::post);

    assertThat(seen).singleElement().satisfies(move -> assertThat(move.player()).isSameAs(refs.wrap(rider, PlayerRef.class)));
    verify(steering, never()).getLocation();
  }

  @Test
  void riderMovesFromTheLastPostedPointAfterTheFirstVehicleMove() {
    standAt(0);
    ride(0, 1);
    assertThat(seen).isEmpty();

    standAt(1);
    tick.incrementAndGet();
    ride(1, 2);
    standAt(3);
    tick.incrementAndGet();
    ride(2, 3);

    assertThat(seen).hasSize(2);
    assertThat(seen.get(0).player()).isSameAs(refs.wrap(rider, PlayerRef.class));
    assertThat(seen.get(0).from().x()).isEqualTo(0D);
    assertThat(seen.get(0).to().x()).isEqualTo(1D);
    assertThat(seen.get(1).from().x()).isEqualTo(1D);
    assertThat(seen.get(1).to().x()).isEqualTo(3D);
  }

  @Test
  void twoVehicleMovesInOneTickPostOnce() {
    standAt(0);
    ride(0, 1);
    standAt(1);
    tick.incrementAndGet();
    ride(1, 2);
    standAt(2);
    ride(2, 3);

    assertThat(seen).hasSize(1);
    tick.incrementAndGet();
    ride(3, 4);
    assertThat(seen).hasSize(2);
    assertThat(seen.get(1).from().x()).isEqualTo(1D);
    assertThat(seen.get(1).to().x()).isEqualTo(2D);
  }

  @Test
  void tinyMovesAccumulateUntilPastThePaperThreshold() {
    standAt(0);
    ride(0, 1);
    standAt(0.03D);
    tick.incrementAndGet();
    ride(1, 2);
    assertThat(seen).isEmpty();

    standAt(0.07D);
    tick.incrementAndGet();
    ride(2, 3);

    assertThat(seen).singleElement().satisfies(move -> {
      assertThat(move.from().x()).isEqualTo(0D);
      assertThat(move.to().x()).isEqualTo(0.07D);
    });
  }

  @Test
  void aLongPauseOrAnotherVehicleStartsOver() {
    standAt(0);
    ride(0, 1);
    standAt(50);
    tick.addAndGet(40L);
    ride(1, 2);
    assertThat(seen).isEmpty();

    when(cart.getUniqueId()).thenReturn(UUID.randomUUID());
    standAt(60);
    tick.incrementAndGet();
    ride(2, 3);
    assertThat(seen).isEmpty();

    standAt(61);
    tick.incrementAndGet();
    ride(3, 4);
    assertThat(seen).singleElement().satisfies(move -> assertThat(move.from().x()).isEqualTo(60D));
  }

  @Test
  void everyPriorityOfOneVehicleMoveSeesTheSameMoveAndCancelCarriesOver() {
    List<Boolean> cancelledAtHigh = new ArrayList<>();
    bus.register(this, PlayerMoveEvent.class, EventPriority.LOW, move -> move.setCancelled(true));
    bus.register(this, PlayerMoveEvent.class, EventPriority.HIGH, false, move -> cancelledAtHigh.add(move.isCancelled()));
    standAt(0);
    VehicleMoveEvent first = moved(cart, 0, 1);
    for (EventPriority priority : List.of(EventPriority.LOW, EventPriority.NORMAL, EventPriority.HIGH)) {
      translation.bridge(first, core -> bus.post(core, priority));
    }
    standAt(1);
    tick.incrementAndGet();
    VehicleMoveEvent second = moved(cart, 1, 2);
    for (EventPriority priority : List.of(EventPriority.LOW, EventPriority.NORMAL, EventPriority.HIGH)) {
      translation.bridge(second, core -> bus.post(core, priority));
    }

    assertThat(seen).hasSize(1);
    assertThat(cancelledAtHigh).containsExactly(true);
    assertThat(scheduled).hasSize(1);
  }

  @Test
  void cancelledRiderMoveDismountsAndSendsTheRiderBackNextTick() {
    bus.register(this, PlayerMoveEvent.class, EventPriority.HIGH, move -> move.setCancelled(true));
    PlayerRef player = refs.wrap(rider, PlayerRef.class);
    standAt(0);
    ride(0, 1);
    standAt(1);
    tick.incrementAndGet();
    translation.bridge(moved(cart, 1, 2), core -> bus.post(core, EventPriority.HIGH));
    verify(rider, never()).leaveVehicle();

    scheduled.forEach(Runnable::run);

    verify(rider).leaveVehicle();
    verify(player).teleport(any(Loc.class), any(TeleportCause.class));
    verify(cart, never()).teleport(any(Location.class));
  }

  @Test
  void cancelUndoneAtALaterPriorityLeavesTheRiderSeated() {
    bus.register(this, PlayerMoveEvent.class, EventPriority.LOW, move -> move.setCancelled(true));
    bus.register(this, PlayerMoveEvent.class, EventPriority.HIGH, false, move -> move.setCancelled(false));
    standAt(0);
    ride(0, 1);
    standAt(1);
    tick.incrementAndGet();
    VehicleMoveEvent event = moved(cart, 1, 2);
    translation.bridge(event, core -> bus.post(core, EventPriority.LOW));
    translation.bridge(event, core -> bus.post(core, EventPriority.HIGH));

    scheduled.forEach(Runnable::run);

    verify(rider, never()).leaveVehicle();
  }

  @Test
  void aRiderOwnedByAnotherRegionIsNotRead() {
    when(scheduler.owns(any(EntityRef.class))).thenReturn(false);
    standAt(0);
    ride(0, 1);
    standAt(1);
    tick.incrementAndGet();
    ride(1, 2);

    assertThat(seen).isEmpty();
    verify(rider, never()).getLocation();
  }

  private void ride(double fromX, double toX) {
    translation.bridge(moved(cart, fromX, toX), this::post);
  }

  private void post(art.arcane.adapt.platform.event.AdaptEvent event) {
    bus.post(event, EventPriority.NORMAL);
  }

  private VehicleMoveEvent moved(org.bukkit.entity.Vehicle vehicle, double fromX, double toX) {
    return new VehicleMoveEvent(vehicle, new Location(world, fromX, 64, 0), new Location(world, toX, 64, 0));
  }

  private void standAt(double x) {
    when(rider.getLocation()).thenReturn(new Location(world, x, 65, 0));
  }
}
