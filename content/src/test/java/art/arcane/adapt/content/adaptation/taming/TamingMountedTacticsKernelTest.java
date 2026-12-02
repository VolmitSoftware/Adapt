package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Mounted Tactics hands a rider the charge kernel as soon as they learn it, not only on the next mount. */
class TamingMountedTacticsKernelTest {
  @TempDir
  Path data;

  private final Map<Id, Integer> granted = new ConcurrentHashMap<>();
  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    AdaptPorts.install(MotionPort.class, new MotionPort() {
      @Override
      public boolean available() {
        return true;
      }

      @Override
      public void grant(PlayerRef who, Id kernel, MotionTuning tuning) {
        granted.put(kernel, tuning.level());
      }
    });
    platform = TestPlatform.builder(data).build();
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillTaming.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(MotionPort.class);
  }

  @Test
  void learningItMidRideGrantsTheChargeKernel() {
    FakeLiving horse = platform.world().add(new FakeLiving(Id.minecraft("horse"), new Loc(platform.world(), 0.5D, 61D, 0.5D)));
    horse.addPassenger(player);

    learn(3);
    platform.scheduler().advance(1);

    assertThat(granted).containsEntry(TamingDeclarations.KERNEL_MOUNT, 3);
  }

  @Test
  void learningItOnFootGrantsNothing() {
    learn(3);
    platform.scheduler().advance(1);

    assertThat(granted).doesNotContainKey(TamingDeclarations.KERNEL_MOUNT);
  }

  private void learn(int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("taming");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof TamingMountedTactics) {
        profile.getData().getSkillLine("taming").setAdaptation(adaptation, level);
      }
    }
  }
}
