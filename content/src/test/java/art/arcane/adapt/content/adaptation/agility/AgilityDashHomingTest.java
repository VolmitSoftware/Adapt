package art.arcane.adapt.content.adaptation.agility;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.motion.MotionListener;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A pair's homing target reaches both predicted dash kernels at once and leaves them when it ends. */
class AgilityDashHomingTest {
  @TempDir
  Path data;
  private SignatureBench bench;

  @AfterEach
  void stop() {
    if (bench != null) {
      AgilityDash.homeOn(bench.player, null);
      bench.close();
    }
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void homingScalarsAreEmptyUntilATargetIsSet() {
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    Map<String, Double> scalars = new HashMap<>();

    AgilityDash.homingScalars(bench.player, scalars);
    assertThat(scalars).isEmpty();

    AgilityDash.homeOn(bench.player, new AgilityDash.Homing(new Vec3(6.5D, 61D, 0.5D), 0.2D, 1.5D, 10));
    AgilityDash.homingScalars(bench.player, scalars);

    assertThat(scalars).containsEntry("homeX", 6.5D).containsEntry("homeZ", 0.5D).containsEntry("homeTurn", 0.2D)
        .containsEntry("homeReach", 1.5D).containsEntry("homeTicks", 10D);
  }

  @Test
  void homeOnRegrantsAirDashWithTheTarget() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    bench = new SignatureBench(data, List.of(SkillAgility.class));
    AgilityAirDash dash = bench.registry.getSkill("agility").getAdaptations().stream()
        .filter(AgilityAirDash.class::isInstance).map(AgilityAirDash.class::cast).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("agility").setAdaptation(dash, 1);
    bench.advance(25);
    assertThat(port.tunings).containsKey(AgilityMotionIds.KERNEL_AIR_DASH);

    AgilityDash.homeOn(bench.player, new AgilityDash.Homing(new Vec3(6.5D, 61D, 0.5D), 0.2D, 1.5D, 10));
    assertThat(port.tunings.get(AgilityMotionIds.KERNEL_AIR_DASH).scalar("homeTurn", 0D)).isEqualTo(0.2D);

    AgilityDash.homeOn(bench.player, null);
    assertThat(port.tunings.get(AgilityMotionIds.KERNEL_AIR_DASH).scalar("homeTurn", 0D)).isZero();
  }

  @Test
  void homeOnRegrantsSkyrunnerWithTheTarget() {
    Port port = new Port();
    AdaptPorts.install(MotionPort.class, port);
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillStealth.class));
    bench.kit.mutate("agility", "stealth");
    Skyrunner sky = bench.upgrade("agility", Skyrunner.class, 1);
    bench.advance(25);
    assertThat(port.tunings).containsKey(AgilityMotionIds.KERNEL_SKYRUNNER);

    AgilityDash.homeOn(bench.player, new AgilityDash.Homing(new Vec3(6.5D, 61D, 0.5D), 0.2D, 1.5D, 10));
    assertThat(port.tunings.get(AgilityMotionIds.KERNEL_SKYRUNNER).scalar("homeX", 0D)).isEqualTo(6.5D);

    AgilityDash.homeOn(bench.player, null);
    assertThat(port.tunings.get(AgilityMotionIds.KERNEL_SKYRUNNER).scalar("homeTurn", 0D)).isZero();
    sky.regrant(bench.player);
    assertThat(port.tunings.get(AgilityMotionIds.KERNEL_SKYRUNNER).scalar("homeTurn", 0D)).isZero();
  }

  private static final class Port implements MotionPort {
    private final Map<Id, MotionTuning> tunings = new HashMap<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      tunings.put(kernel, tuning);
    }

    @Override
    public Subscription onAct(Id kernel, MotionListener listener) {
      return Subscription.NONE;
    }
  }
}
