package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.event.AdaptationUnlearnEvent;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.viewer.ScreenFx;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.kinetics.motion.KineticsMotionIds;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.offset;

/** Kinetics state that must end with the thing it belongs to: a mode, a jump, a spear in hand, a moving mount. */
class KineticsLifecycleRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("KineticsLifecycle", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    AdaptPorts.uninstall(ScreenPort.class);
    AdaptPorts.uninstall(MotionPort.class);
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aDiveEndedByLosingTheAbilityMidAirStopsTheRushVignette() {
    List<String> screen = diveScreen();
    KineticsTerminalToggle toggle = learn(KineticsTerminalToggle.class, 1);

    player.setGameMode(GameMode.SPECTATOR);
    awaitInactive(toggle);
    move();

    assertThat(screen).last().isEqualTo("stop " + AdaptIds.ScreenEffects.SCREEN_RUSH);
  }

  @Test
  void unlearningTerminalToggleMidDiveStopsTheRushVignette() {
    List<String> screen = diveScreen();

    learn(KineticsTerminalToggle.class, 0);
    adapt.post(new AdaptationUnlearnEvent(player, KineticsTerminalToggle.ID, Id.adapt("kinetics"), 1, 0, 0L, false));
    move();

    assertThat(screen).last().isEqualTo("stop " + AdaptIds.ScreenEffects.SCREEN_RUSH);
  }

  /** Active levels are cached for one wall-clock tick; waits until the cache sees the change. */
  private void awaitInactive(Adaptation<?> adaptation) {
    long deadline = System.currentTimeMillis() + 2000L;
    while (adaptation.getActiveLevel(player) > 0) {
      if (System.currentTimeMillis() > deadline) {
        throw new AssertionError(adaptation.getId() + " stayed active");
      }
      try {
        Thread.sleep(10L);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new AssertionError(e);
      }
    }
  }

  /** Starts a dive mid-air and returns what the screen port was told. */
  private List<String> diveScreen() {
    List<String> screen = new ArrayList<>();
    AdaptPorts.install(ScreenPort.class, new ScreenPort() {
      @Override
      public boolean play(PlayerRef viewer, ScreenFx effect) {
        screen.add("play " + effect.effect());
        return true;
      }

      @Override
      public void stop(PlayerRef viewer, Id effect) {
        screen.add("stop " + effect);
      }
    });
    learn(KineticsTerminalToggle.class, 1);
    player.setOnGround(false);
    player.setTicksLived(100);
    move();
    player.setTicksLived(120);
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    assertThat(screen).last().isEqualTo("play " + AdaptIds.ScreenEffects.SCREEN_RUSH);
    return screen;
  }

  @Test
  void moonJumpLandsItsOwnJumpsWithoutFallDamage() {
    KineticsMoonJump moon = learn(KineticsMoonJump.class, 5);

    adapt.post(new PlayerJumpEvent(player, player.location()));
    assertThat(3D + total(Attributes.SAFE_FALL_DISTANCE)).isGreaterThanOrEqualTo(KineticsMoonJump.baseJumpHeight(5));

    player.setSneaking(true);
    adapt.post(new PlayerJumpEvent(player, player.location()));
    double levelPercent = moon.getLevelPercent(5);
    KineticsJumpBoost.Hop hop = new KineticsJumpBoost.Hop(
        KineticsMoonJump.jumpBonus(moon.getConfig().jumpBonusBase, moon.getConfig().jumpBonusFactor, levelPercent),
        KineticsMoonJump.gravityReduction(moon.getConfig().gravityReductionBase, moon.getConfig().gravityReductionFactor,
            levelPercent),
        KineticsMoonJump.floatWindowTicks(moon.getConfig().floatWindowTicksBase, moon.getConfig().floatWindowTicksFactor,
            levelPercent));
    double peak = KineticsJumpPhysics.flight(0.42D + total(Attributes.JUMP_STRENGTH),
        1D + total(Attributes.GRAVITY), hop.floatWindowTicks()).peak();
    assertThat(peak).isGreaterThan(KineticsMoonJump.baseJumpHeight(5));
    assertThat(3D + total(Attributes.SAFE_FALL_DISTANCE)).isGreaterThanOrEqualTo(peak);
    assertThat(KineticsMoonJump.hopFlight(KineticsMoonJump.baseJumpHeight(5), hop).peak()).isCloseTo(peak,
        offset(1.0e-6D));
  }

  @Test
  void lungeConductorArmsItsKernelOnlyForASpearThatLunges() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    FakeItem spear = FakeItem.of("iron_spear");
    player.holding(spear);
    KineticsLungeConductor conductor = learn(KineticsLungeConductor.class, 3);

    pulse(conductor, "grantKernel");
    assertThat(kernels.granted).contains(KineticsMotionIds.KERNEL_LUNGE);
    assertThat(kernels.charges.getOrDefault(KineticsMotionIds.KERNEL_LUNGE, 0)).isZero();

    spear.setEnchantment(Id.minecraft("lunge"), 1);
    pulse(conductor, "grantKernel");
    assertThat(kernels.charges.getOrDefault(KineticsMotionIds.KERNEL_LUNGE, 0)).isEqualTo(1);
  }

  @Test
  void lettingGoOfTheDiveKeyTakesThePredictedPullBack() {
    Kernels kernels = predictedDive();

    player.setSneaking(false);
    adapt.post(new PlayerToggleSneakEvent(player, false));

    assertThat(kernels.charges.get(KineticsMotionIds.KERNEL_METEOR)).isZero();
  }

  @Test
  void puttingTheMaceAwayTakesThePredictedPullBack() {
    Kernels kernels = predictedDive();

    player.holding(FakeItem.of("iron_sword"));
    fall();
    int away = kernels.charges.get(KineticsMotionIds.KERNEL_METEOR);
    player.holding(FakeItem.of("mace"));
    fall();

    assertThat(away).isZero();
    assertThat(kernels.charges.get(KineticsMotionIds.KERNEL_METEOR)).isEqualTo(1);
  }

  /** A Meteor Cadence dive on a client that predicts it, one fall step in. */
  private Kernels predictedDive() {
    Kernels kernels = new Kernels();
    AdaptPorts.install(MotionPort.class, kernels);
    learn(KineticsMeteorCadence.class, 3);
    player.holding(FakeItem.of("mace"));
    player.setOnGround(false);
    player.setSneaking(true);
    fall();
    assertThat(kernels.charges.get(KineticsMotionIds.KERNEL_METEOR)).isEqualTo(1);
    return kernels;
  }

  private void fall() {
    Loc from = player.location();
    Loc to = from.add(0D, -0.5D, 0D);
    player.moveTo(to);
    adapt.post(new PlayerMoveEvent(player, from, to));
  }

  @Test
  void mountedShockScoresHowFastTheMountMoves() {
    KineticsMountedShock shock = learn(KineticsMountedShock.class, 5);
    player.holding(FakeItem.of("iron_spear"));
    FakeLiving horse = new FakeLiving(Id.minecraft("horse"), new Loc(platform.world(), 0.5D, 61D, 0.5D));
    platform.world().add(horse);
    platform.host().track(horse);
    horse.addPassenger(player);
    FakeLiving zombie = new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 2.5D, 61D, 0.5D));
    zombie.trait(EntityTrait.MONSTER);
    zombie.trait(EntityTrait.ENEMY);
    platform.world().add(zombie);
    platform.host().track(zombie);

    double x = 0.5D;
    for (int tick = 0; tick < 10; tick++) {
      x += 0.5D;
      horse.moveTo(new Loc(platform.world(), x, 61D, 0.5D));
      player.moveTo(new Loc(platform.world(), x, 62D, 0.5D));
      platform.scheduler().advance(1);
      pulse(shock, "sampleMount");
    }
    EntityDamageByEntityEvent hit = adapt.post(new EntityDamageByEntityEvent(zombie, player, player,
        DamageCause.ENTITY_ATTACK, Id.minecraft("player_attack"), 4D, false, FinalDamage.IDENTITY));

    assertThat(hit.damage()).isGreaterThan(4D);
  }

  @Test
  void phalanxReachLeavesWhenTheSpearIsSwappedOutOfTheMainHand() {
    FakeItem spear = FakeItem.of("iron_spear");
    FakeItem sword = FakeItem.of("iron_sword");
    player.holding(spear);
    player.inventory().setOffHand(sword);
    learn(KineticsPhalanxReach.class, 5);
    adapt.post(new PlayerItemHeldEvent(player, 1, player.inventory().heldSlot()));
    // Lets the first owner pulse run now; the next is two wall-clock seconds away.
    platform.scheduler().advance(1);
    assertThat(player.modifiers(Attributes.ENTITY_INTERACTION_RANGE)).isNotEmpty();

    player.inventory().setMainHand(sword);
    player.inventory().setOffHand(spear);
    adapt.post(new PlayerSwapHandItemsEvent(player, sword, spear));
    platform.scheduler().advance(1);

    assertThat(player.modifiers(Attributes.ENTITY_INTERACTION_RANGE)).isEmpty();
  }

  /** Runs one owner pulse now; owner pulses follow the wall clock, which these tests do not wait for. */
  private void pulse(Adaptation<?> adaptation, String method) {
    try {
      Method pulse = adaptation.getClass().getDeclaredMethod(method, PlayerRef.class);
      pulse.setAccessible(true);
      pulse.invoke(adaptation, player);
    } catch (ReflectiveOperationException e) {
      throw new AssertionError(e);
    }
  }

  private double total(Id attribute) {
    double total = 0D;
    for (AttributeMod modifier : player.modifiers(attribute)) {
      total += modifier.amount();
    }
    return total;
  }

  private void move() {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0D, -0.5D, 0D)));
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    for (Adaptation<?> adaptation : adapt.core().getAdaptServer().getSkillRegistry().getSkill("kinetics").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  /** A client that runs kernels and keeps the charges the server sets. */
  private static final class Kernels implements MotionPort {
    private final List<Id> granted = new ArrayList<>();
    private final Map<Id, Integer> charges = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      granted.add(kernel);
    }

    @Override
    public MotionState state(PlayerRef player, Id kernel) {
      return MotionState.IDLE.withCharges(charges.getOrDefault(kernel, 0));
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int value, int cooldownTicks) {
      charges.put(kernel, value);
    }
  }
}
