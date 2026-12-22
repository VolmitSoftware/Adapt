package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Comet;
import art.arcane.adapt.content.adaptation.rift.RiftDescent;
import art.arcane.adapt.content.adaptation.rift.upgraded.Voidborn;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift leading Kinetics, third ability: Anchor Rift turns a Rift Descent press with a mace, out of levitation or a launch, into a landing smash. */
class AnchorRiftTest {
  private static final double HIGH = SignatureBench.Y + 19D;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillKinetics.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void droppingOutOfLevitationWithAMaceSmashesTheLandingUpToTheFirstLevelCap() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("rift", "kinetics", AbilitySlot.THIRD, AnchorRift.class)).isNotNull();
    bench.player.holding(new FakeItem(Id.minecraft("mace"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    assertThat(bench.player.effect(RiftDescent.LEVITATION)).isNull();
    land();

    assertThat(zombie.damageTaken()).isCloseTo(8D * 0.75D, within(1.0E-9D));
    assertThat(bench.player.heardSounds()).isNotEmpty();
  }

  @Test
  void theTopLevelCountsSixteenBlocks() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(new FakeItem(Id.minecraft("mace"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    land();

    assertThat(zombie.damageTaken()).isCloseTo(16D * 0.75D, within(1.0E-9D));
  }

  @Test
  void withoutAMaceTheReleaseIsAPlainFall() {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, 3);
    bench.player.holding(new FakeItem(Id.minecraft("iron_sword"), 1));
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    release();
    land();

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aDescentPressDuringAWindChargeLaunchStopsTheClimbAndSmashesTheLanding() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    launch(1.0D);
    rise(SignatureBench.Y + 5D);
    bench.player.setVelocity(new Vec3(0D, 0.6D, 0D));
    press();

    assertThat(bench.player.velocity().y()).isLessThanOrEqualTo(0D);
    landFrom(SignatureBench.Y + 5D);
    assertThat(zombie.damageTaken()).isCloseTo(5D * 0.75D, within(1.0E-9D));
  }

  @Test
  void aDescentPressAtTheApexOfALaunchStillAnchors() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    launch(1.0D);
    rise(SignatureBench.Y + 6D);
    rise(SignatureBench.Y + 5D);
    press();
    landFrom(SignatureBench.Y + 5D);

    assertThat(zombie.damageTaken()).isCloseTo(5D * 0.75D, within(1.0E-9D));
  }

  @Test
  void aPressAfterFallingPastTheGraceIsLeftToMeteorCadence() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    launch(1.0D);
    rise(SignatureBench.Y + 6D);
    rise(SignatureBench.Y + 4D);
    press();
    landFrom(SignatureBench.Y + 4D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aLaunchNeedsNoLevitation() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    launch(1.0D);
    rise(SignatureBench.Y + 4D);
    assertThat(bench.player.effect(RiftDescent.LEVITATION)).isNull();
    press();
    landFrom(SignatureBench.Y + 4D);

    assertThat(zombie.damageTaken()).isCloseTo(4D * 0.75D, within(1.0E-9D));
  }

  @Test
  void climbingALadderAndSneakingDoesNothing() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.player.setClimbing(true);

    launch(1.0D);
    rise(SignatureBench.Y + 4D);
    press();
    bench.player.setClimbing(false);
    landFrom(SignatureBench.Y + 4D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void risingInABubbleColumnOrSwimmingUpDoesNothing() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.world.set(0, SignatureBench.Y, 0, "bubble_column");

    launch(1.0D);
    bench.world.set(0, SignatureBench.Y, 0, "air");
    bench.player.setInWater(true);
    rise(SignatureBench.Y + 4D);
    press();
    bench.player.setInWater(false);
    landFrom(SignatureBench.Y + 4D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void aSlimeBounceDoesNotOpenAWindow() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    bench.world.set(0, SignatureBench.Y - 1, 0, "slime_block");

    launch(1.0D);
    rise(SignatureBench.Y + 1.9D);
    rise(SignatureBench.Y + 2.7D);
    rise(SignatureBench.Y + 3.4D);
    rise(SignatureBench.Y + 4D);
    press();
    landFrom(SignatureBench.Y + 4D);

    assertThat(zombie.damageTaken()).isZero();
  }

  @Test
  void anOrdinaryJumpDoesNotOpenAWindow() {
    learn(1);
    AnchorRift anchor = bench.handler("rift", "kinetics", AbilitySlot.THIRD, AnchorRift.class);

    launch(0.42D);
    rise(SignatureBench.Y + 1.25D);
    press();

    assertThat(bench.ready(anchor)).isTrue();
  }

  @Test
  void aLaunchWithLessThanThreeBlocksOfAirBelowDoesNothing() {
    learn(1);
    AnchorRift anchor = bench.handler("rift", "kinetics", AbilitySlot.THIRD, AnchorRift.class);

    launch(1.0D);
    press();

    assertThat(bench.ready(anchor)).isTrue();
  }

  @Test
  void theLaunchPathRespectsTheCooldown() {
    learn(1);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);
    launch(1.0D);
    rise(SignatureBench.Y + 4D);
    press();
    landFrom(SignatureBench.Y + 4D);
    double first = zombie.damageTaken();
    bench.player.setSneaking(false);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, false));

    launch(1.0D);
    rise(SignatureBench.Y + 4D);
    press();
    landFrom(SignatureBench.Y + 4D);

    assertThat(first).isCloseTo(4D * 0.75D, within(1.0E-9D));
    assertThat(zombie.damageTaken()).isCloseTo(first, within(1.0E-9D));
  }

  @Test
  void theLaunchPressGrantsRiftDescentFallProtection() {
    learn(1);

    launch(1.0D);
    rise(SignatureBench.Y + 4D);
    press();

    assertThat(bench.player.modifiers(Attributes.FALL_DAMAGE_MULTIPLIER))
        .anySatisfy((AttributeMod mod) -> assertThat(mod.amount()).isEqualTo(-1D));
  }

  @Test
  void theKernelIsArmedOnlyWhileTheServerWouldAccept() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    try {
      learn(1);
      launch(1.0D);
      assertThat(port.charges).isZero();
      rise(SignatureBench.Y + 2D);
      assertThat(port.charges).isZero();
      rise(SignatureBench.Y + 3D);
      assertThat(port.charges).isEqualTo(1);
      rise(SignatureBench.Y + 5D);
      rise(SignatureBench.Y + 3D);
      assertThat(port.charges).isZero();
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void theKernelIsNotArmedOnCooldown() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    try {
      learn(1);
      launch(1.0D);
      rise(SignatureBench.Y + 4D);
      press();
      landFrom(SignatureBench.Y + 4D);
      port.charges = 0;

      launch(1.0D);
      rise(SignatureBench.Y + 3D);
      rise(SignatureBench.Y + 4D);

      assertThat(port.charges).isZero();
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void aRefusedPredictedDiveIsEndedByTheServer() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    try {
      learn(1);
      launch(1.0D);
      rise(SignatureBench.Y + 3D);
      assertThat(port.listener).isNotNull();
      rise(SignatureBench.Y + 5D);
      rise(SignatureBench.Y + 3D);
      bench.advance(4);

      port.listener.acted(bench.player, MotionResult.act(MotionState.IDLE, Vec3.ZERO)
          .withCue(FxCue.of(AnchorRiftKernel.CUE)));
      bench.advance(1);

      assertThat(port.entered).containsExactly(0);
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void aPredictedDiveTheSneakPressAlreadyBookedKeepsDiving() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    try {
      learn(1);
      launch(1.0D);
      rise(SignatureBench.Y + 3D);
      press();
      port.listener.acted(bench.player, MotionResult.act(MotionState.IDLE, Vec3.ZERO)
          .withCue(FxCue.of(AnchorRiftKernel.CUE)));
      bench.advance(1);

      assertThat(port.entered).containsExactly(AnchorRiftKernel.DIVING);
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void aPredictedDiveWhoseSneakPressArrivesSecondKeepsDiving() throws InterruptedException {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    try {
      learn(1);
      launch(1.0D);
      rise(SignatureBench.Y + 3D);
      Thread network = new Thread(() -> port.listener.acted(bench.player,
          MotionResult.act(MotionState.IDLE, Vec3.ZERO).withCue(FxCue.of(AnchorRiftKernel.CUE))));
      network.start();
      network.join();
      press();
      bench.advance(1);

      assertThat(port.entered).containsExactly(AnchorRiftKernel.DIVING);
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }
  }

  @Test
  void cometHeldDuringTheDiveDoesNotStackGravity() {
    learn(1);
    bench.upgrade("kinetics", Comet.class, 1);

    launch(1.0D);
    rise(SignatureBench.Y + 5D);
    press();
    Loc from = bench.player.location();
    Loc down = from.withY(SignatureBench.Y + 4D);
    bench.player.moveTo(down);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, down));

    assertThat(bench.player.modifiers(Attributes.GRAVITY))
        .noneSatisfy((AttributeMod mod) -> assertThat(mod.key().toString()).contains("dive-gravity").contains("rift"));
  }

  private void learn(int level) {
    bench.ability("rift", "kinetics", AbilitySlot.THIRD, level);
    bench.upgrade("rift", Voidborn.class, 1);
    bench.player.holding(new FakeItem(Id.minecraft("mace"), 1));
    for (int x = -4; x <= 4; x++) {
      for (int z = -4; z <= 4; z++) {
        bench.world.set(x, SignatureBench.Y - 1, z, "stone");
      }
    }
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D));
    bench.player.setOnGround(true);
  }

  /** One move off the ground at {@code speed} blocks per tick, as a wind charge or a vanilla jump starts. */
  private void launch(double speed) {
    Loc from = new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D);
    Loc to = from.withY(SignatureBench.Y + speed);
    bench.player.moveTo(to);
    bench.player.setOnGround(false);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void rise(double y) {
    Loc from = bench.player.location();
    Loc to = from.withY(y);
    bench.player.moveTo(to);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
  }

  private void press() {
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void landFrom(double y) {
    Loc from = bench.player.location().withY(y);
    Loc mid = from.withY(SignatureBench.Y + 1D);
    bench.player.moveTo(mid);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, mid));
    Loc ground = from.withY(SignatureBench.Y);
    bench.player.moveTo(ground);
    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, mid, ground));
  }

  /** A motion port that keeps the last charge and every phase the server put the dive into. */
  private static final class Port implements MotionPort {
    private int charges;
    private final List<Integer> entered = new ArrayList<>();
    private MotionListener listener;

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
      if (AnchorRiftKernel.ID.equals(kernel)) {
        this.charges = charges;
      }
    }

    @Override
    public boolean enter(PlayerRef player, Id kernel, int phase, Vec3 memory) {
      if (AnchorRiftKernel.ID.equals(kernel)) {
        entered.add(phase);
      }
      return true;
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      if (AnchorRiftKernel.ID.equals(kernel)) {
        this.listener = listener;
      }
      return Subscription.NONE;
    }
  }

  private void release() {
    bench.upgrade("rift", Voidborn.class, 1);
    bench.player.moveTo(new Loc(bench.world, 0.5D, HIGH, 0.5D));
    bench.player.setOnGround(false);
    bench.player.addEffect(EffectInstance.of(RiftDescent.LEVITATION, 200, 0));
    bench.player.setSneaking(true);
    bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
  }

  private void land() {
    Loc from = bench.player.location();
    Loc mid = from.withY(HIGH - 4D);
    bench.player.moveTo(mid);
    bench.adapt.post(new PlayerMoveEvent(bench.player, from, mid));
    Loc ground = from.withY(SignatureBench.Y);
    bench.player.moveTo(ground);
    bench.player.setOnGround(true);
    bench.adapt.post(new PlayerMoveEvent(bench.player, mid, ground));
  }
}
