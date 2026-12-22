package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.util.common.input.ReportedJumps;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** The hooks pair abilities use on Rift Blink, its landing search, Rift Gate and Rift Access. */
class RiftBaseHooksTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private final List<Subscription> subscriptions = new ArrayList<>();

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("HookBase", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    for (int x = -20; x <= 45; x++) {
      for (int z = -4; z <= 4; z++) {
        platform.world().set(x, 60, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    for (Subscription subscription : subscriptions) {
      subscription.cancel();
    }
    ReportedJumps.reporting(player.uuid(), false);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void onBlinkHearsTheDepartureOfARiftBlink() {
    learn(RiftBlink.ID, 3);
    AtomicReference<Loc> from = new AtomicReference<>();
    Loc origin = player.location();
    subscriptions.add(RiftBlink.onBlink((PlayerRef p, Loc departed) -> from.set(departed)));

    doubleJump();

    assertThat(player.location().distance(origin)).isGreaterThan(1D);
    assertThat(from.get()).isNotNull();
    assertThat(from.get().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void aPressTakeoverUsesThePressInsteadOfBlinking() {
    learn(RiftBlink.ID, 3);
    AtomicInteger used = new AtomicInteger();
    Loc origin = player.location();
    subscriptions.add(RiftBlink.pressTakeover(Id.adapt("test/takeover"),
        (PlayerRef p) -> p.uuid().equals(player.uuid()), (PlayerRef p) -> used.incrementAndGet()));

    doubleJump();

    assertThat(used.get()).isEqualTo(1);
    assertThat(player.location().distance(origin)).isLessThan(0.5D);
  }

  @Test
  void aStandableOverrideLetsTheLandingSearchStopOverLava() {
    for (int x = 4; x <= 20; x++) {
      for (int z = -1; z <= 1; z++) {
        platform.world().set(x, 60, z, "air");
        platform.world().set(x, 58, z, "lava");
      }
    }
    RiftBlinkPath.Shape shape = new RiftBlinkPath.Shape(10D, 2D, (double verticalAim) -> true,
        RiftBlink.Targeting.DISTANCE, RiftBlink.Landing.SERVER, 5, 0);

    Loc plain = RiftBlinkPath.find(player, new Vec3(1D, 0D, 0D), shape);
    subscriptions.add(RiftBlinkPath.standable((PlayerRef p, BlockRef feet) ->
        feet.relative(0, -1, 0).type().equals(Id.minecraft("lava"))));
    Loc overLava = RiftBlinkPath.find(player, new Vec3(1D, 0D, 0D), shape);

    assertThat(plain).isNotNull();
    assertThat(plain.blockY()).isEqualTo(61);
    assertThat(overLava).isNotNull();
    assertThat(overLava.blockY()).isEqualTo(59);
  }

  @Test
  void aGateChannelRunsDoneWhenItCompletes() {
    RiftGate gate = (RiftGate) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftGate.ID);
    AtomicInteger done = new AtomicInteger();
    AtomicInteger broken = new AtomicInteger();

    gate.channel(player, 10, done::incrementAndGet, broken::incrementAndGet);
    platform.scheduler().advance(11);

    assertThat(done.get()).isEqualTo(1);
    assertThat(broken.get()).isZero();
  }

  @Test
  void aGateChannelBreaksOnMovementAndOnDamage() {
    RiftGate gate = (RiftGate) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftGate.ID);
    AtomicInteger done = new AtomicInteger();
    AtomicInteger broken = new AtomicInteger();

    gate.channel(player, 10, done::incrementAndGet, broken::incrementAndGet);
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(2D, 0D, 0D)));
    gate.channel(player, 10, done::incrementAndGet, broken::incrementAndGet);
    adapt.post(new EntityDamageEvent(player, DamageCause.CUSTOM, Id.minecraft("generic"), 1D, FinalDamage.IDENTITY));
    platform.scheduler().advance(11);

    assertThat(broken.get()).isEqualTo(2);
    assertThat(done.get()).isZero();
  }

  @Test
  void boundContainersListsWhatTheCarriedPortkeysPointAt() {
    platform.world().set(40, 61, 0, "chest").blockEntity(new BlockPos(40, 61, 0));
    platform.world().set(42, 61, 0, "chest").blockEntity(new BlockPos(42, 61, 0));
    player.inventory().setItem(3, BoundEnderPearl.withData(platform.world().blockAt(40, 61, 0)));
    player.enderChest().addItem(BoundEnderPearl.withData(platform.world().blockAt(42, 61, 0)));
    RiftAccess access = (RiftAccess) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftAccess.ID);

    List<Loc> bound = access.boundContainers(player.uuid());

    assertThat(bound).extracting(Loc::blockX).containsExactlyInAnyOrder(40, 42);
  }

  @Test
  void withContainerWritesIntoAFarChestOnlyWithRiftAccess() {
    RiftAccess access = (RiftAccess) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftAccess.ID);
    platform.world().set(40, 61, 0, "chest").blockEntity(new BlockPos(40, 61, 0));
    FakeInventory chest = new FakeInventory();
    platform.world().blockInventory(new BlockPos(40, 61, 0), chest);
    Loc at = new Loc(platform.world(), 40D, 61D, 0D);

    assertThat(access.withContainer(player, at, (InventoryRef inventory) -> true)).isFalse();

    learn(RiftAccess.ID, 1);
    assertThat(access.withContainer(player, at, (InventoryRef inventory) -> {
      inventory.addItem(new FakeItem(Id.minecraft("diamond"), 2));
      return true;
    })).isTrue();
    platform.scheduler().advance(2);

    int diamonds = 0;
    for (ItemRef stack : chest.contents()) {
      if (stack != null && stack.type().equals(Id.minecraft("diamond"))) {
        diamonds += stack.amount();
      }
    }
    assertThat(diamonds).isEqualTo(2);
  }

  private void learn(Id adaptation, int level) {
    profile.getData().getSkillLine("rift").setAdaptation(
        adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(adaptation), level);
  }

  private void doubleJump() {
    ReportedJumps.reporting(player.uuid(), true);
    player.setOnGround(true);
    move();
    player.setOnGround(false);
    press();
    press();
    platform.scheduler().advance(1);
  }

  private void press() {
    ReportedJumps.report(player.uuid(), true);
    ReportedJumps.report(player.uuid(), false);
    move();
  }

  private void move() {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location()));
  }
}
