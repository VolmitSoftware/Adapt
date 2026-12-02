package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionResult;
import art.arcane.adapt.api.motion.MotionState;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.motion.MotionGrant;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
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

/** A hit re-arms the modded Kip-Up kernel, but must not wipe the cooldown its last kip started. */
class KipUpKernelCooldownTest {
  private static final String RECOVERIES = "agility.kip-up.recoveries";

  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;
  private MotionState kernelState = MotionState.IDLE;
  private MotionListener acts;

  @BeforeEach
  void start() {
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      }

      @Override
      public MotionState state(PlayerRef player, Id kernel) {
        return kernel.equals(AgilityMotionIds.KERNEL_KIP_UP) ? kernelState : MotionState.IDLE;
      }

      @Override
      public void charge(PlayerRef player, Id kernel, int charges, int cooldownTicks) {
        if (kernel.equals(AgilityMotionIds.KERNEL_KIP_UP)) {
          kernelState = kernelState.withCharges(charges).withCooldown(cooldownTicks);
        }
      }

      @Override
      public Subscription onAct(Id kernel, MotionListener listener) {
        if (kernel.equals(AgilityMotionIds.KERNEL_KIP_UP)) {
          acts = listener;
        }
        return Subscription.NONE;
      }
    });
    platform = TestPlatform.builder(data).build();
    player = platform.player("Brawler", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillAgility.class));
    profile = adapt.join(player);
    AgilityKipUp kipUp = adapt.core().getAdaptServer().getSkillRegistry().getSkill("agility").getAdaptations().stream()
        .filter(AgilityKipUp.class::isInstance).map(AgilityKipUp.class::cast).findFirst().orElseThrow();
    profile.getData().getSkillLine("agility").setAdaptation(kipUp, 4);
    adapt.awaitTicks(() -> acts != null && MotionGrant.of(AgilityMotionIds.KERNEL_KIP_UP).granted(player.uuid()), 5_000L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void aHitDuringTheCooldownKeepsItAndASecondKipPaysNothing() {
    hit();
    kip();
    int cooldown = kernelState.cooldownTicks();
    assertThat(cooldown).isPositive();

    hit();

    assertThat(kernelState.cooldownTicks()).isEqualTo(cooldown);
    kip();
    assertThat(profile.getData().getStat(RECOVERIES)).isEqualTo(1D);
  }

  private void hit() {
    FakeLiving zombie = platform.world().add(new FakeLiving(Id.minecraft("zombie"), new Loc(platform.world(), 1.5D, 61D, 0.5D)));
    adapt.post(new EntityDamageByEntityEvent(player, zombie, zombie, DamageCause.ENTITY_ATTACK, Id.minecraft("generic"), 2D,
        false, FinalDamage.IDENTITY));
  }

  /** What the platform does when the client's kernel kips: spends the charge, starts the cooldown, tells listeners. */
  private void kip() {
    assertThat(acts).isNotNull();
    MotionState after = kernelState.withCharges(0).withCooldown(60);
    kernelState = after;
    acts.acted(player, MotionResult.act(after, new Vec3(0D, 0.5D, 0D)));
  }
}
