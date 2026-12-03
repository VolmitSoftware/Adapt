package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NetherStriderBondRescueXpTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    player = platform.player("Rider", 0.5D, 61D, 0.5D);
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void backToBackRescuesPayXpOnlyOnce() throws ReflectiveOperationException {
    NetherStriderBond bond = learn(2);

    double first = rescue(bond);
    double second = rescue(bond);

    assertThat(first).isPositive();
    assertThat(second).isZero();
    assertThat(profile.getData().getStat("nether.strider-bond.lava-rescues")).isEqualTo(2D);
  }

  private double rescue(NetherStriderBond bond) throws ReflectiveOperationException {
    double before = profile.getData().getSkillLine("nether").getXp();
    Method finish = NetherStriderBond.class.getDeclaredMethod("finishRescueTeleport", PlayerRef.class, Boolean.class,
        Throwable.class);
    finish.setAccessible(true);
    finish.invoke(bond, player, true, null);
    platform.scheduler().advance(1);
    profile.getData().getSkillLine("nether").flushXpPool(null);
    return profile.getData().getSkillLine("nether").getXp() - before;
  }

  private NetherStriderBond learn(int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof NetherStriderBond bond) {
        profile.getData().getSkillLine("nether").setAdaptation(adaptation, level);
        return bond;
      }
    }
    throw new AssertionError("No Strider Bond");
  }
}
