package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.motion.MotionAbility;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.motion.KernelFakes;
import art.arcane.adapt.content.adaptation.sword.SwordsKernels;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.AbilityHitLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Rift Lunge and Lunge Strike on a client that predicts its own movement. */
class RiftLungePredictedTest {
  @TempDir
  Path data;

  private final Kernels kernels = new Kernels();
  private LungeBench swords;
  private SwordsLungeStrike lunge;

  @BeforeEach
  void start() {
    AdaptPorts.install(MotionPort.class, kernels);
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillRift.class));
    swords.floor(12);
    swords.bench.player.setSprinting(true);
    lunge = swords.learn("swords", SwordsLungeStrike.ID, SwordsLungeStrike.class, 1);
    swords.bench.ability("swords", "rift", AbilitySlot.FIRST, 1);
  }

  @AfterEach
  void stop() {
    swords.close();
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void theClientHoldsStillWhereTheBlinkArrives() {
    mob(7.5D);

    swing();

    Vec3 travelled = Vec3.ZERO;
    Vec3 velocity = Vec3.ZERO;
    MotionAbility blink = SwordsKernels.queued(null);
    MotionTuning tuning = kernels.tunings.get(SwordsDeclarations.KERNEL_RIFT_LUNGE);
    MotionState state = MotionState.IDLE.withCharges(1);
    for (int tick = 0; tick < 4; tick++) {
      KernelFakes.Body body = new KernelFakes.Body();
      body.velocity = velocity;
      MotionResult result = blink.step(body, new KernelFakes.Input(), state, tuning);
      state = result.state().withCharges(result.state().charges() - result.chargeSpend());
      velocity = result.acted() ? result.velocity() : velocity;
      travelled = travelled.add(velocity);
    }
    assertThat(travelled.z()).isCloseTo(5.8D, within(1.0E-9D));
    assertThat(velocity).isEqualTo(Vec3.ZERO);
  }

  @Test
  void theClientHoldsNoLungeWhileABlinkMayTakeTheSwing() {
    lunge.onTick();

    assertThat(lungeCharges()).isZero();
  }

  @Test
  void theClientLungesOnlyWhileTheBlinkCoolsDown() throws ReflectiveOperationException, InterruptedException {
    Field cooldown = PairAbility.Config.class.getDeclaredField("cooldownMillisByLevel");
    cooldown.setAccessible(true);
    cooldown.set(swords.bench.handler("swords", "rift", RiftLunge.class).getConfig(), new long[]{200L});
    lunge.onTick();
    mob(7.5D);

    swing();
    int cooling = lungeCharges();
    Thread.sleep(210L);
    swords.bench.advance(5);

    assertThat(cooling).isEqualTo(1);
    assertThat(lungeCharges()).isZero();
    assertThat(kernels.charges).doesNotContainKey(SwordsDeclarations.KERNEL_LUNGE_PUSH);
  }

  @Test
  void aSwingThatDoesNotBlinkIsLungedByTheServer() {
    lunge.onTick();

    swing();

    assertThat(kernels.charges.get(SwordsDeclarations.KERNEL_LUNGE_PUSH)).isEqualTo(1);
    assertThat(kernels.tunings.get(SwordsDeclarations.KERNEL_LUNGE_PUSH).scalar(SwordsKernels.VZ, 0D)).isPositive();
  }

  @Test
  void aHitWhileTheLungeIsWithheldIsLungedByTheServer() {
    lunge.onTick();
    AbilityHitLiving near = mob(2.5D);

    swords.bench.kit.hit(swords.bench.player, near, 2D, false);
    swords.bench.advance(2);

    assertThat(swords.bench.player.velocity().z()).isPositive();
  }

  @Test
  void withoutRiftLungeTheClientKeepsItsLunge() {
    swords.bench.kit.learn("swords", "rift", AbilitySlot.FIRST, 0);
    lunge.onTick();

    swing();
    swords.bench.kit.hit(swords.bench.player, mob(2.5D), 2D, false);
    swords.bench.advance(2);

    assertThat(lungeCharges()).isEqualTo(1);
    assertThat(kernels.charges).doesNotContainKey(SwordsDeclarations.KERNEL_LUNGE_PUSH);
    assertThat(swords.bench.player.velocity()).isEqualTo(Vec3.ZERO);
  }

  private int lungeCharges() {
    return kernels.charges.getOrDefault(SwordsDeclarations.KERNEL_LUNGE, 0);
  }

  private AbilityHitLiving mob(double z) {
    AbilityHitLiving mob = new AbilityHitLiving(swords.bench.adapt, lunge, Id.minecraft("zombie"),
        new Loc(swords.bench.world, 0.5D, 61D, z));
    mob.trait(EntityTrait.MONSTER);
    mob.trait(EntityTrait.ENEMY);
    return swords.bench.world.add(mob);
  }

  private void swing() {
    swords.bench.adapt.post(new PlayerInteractEvent(swords.bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND,
        swords.bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  /** A client that runs kernels and keeps the tunings and charges the server sets. */
  private static final class Kernels implements MotionPort {
    private final Map<Id, MotionTuning> tunings = new ConcurrentHashMap<>();
    private final Map<Id, Integer> charges = new ConcurrentHashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      tunings.put(kernel, tuning);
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
