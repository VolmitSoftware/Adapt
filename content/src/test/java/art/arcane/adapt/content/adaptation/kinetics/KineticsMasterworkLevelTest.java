package art.arcane.adapt.content.adaptation.kinetics;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.engine.world.AdaptPlayer;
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

class KineticsMasterworkLevelTest {
  private static final double EPSILON = 1.0E-9D;

  @TempDir
  Path data;

  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    player = platform.player("Bouncer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillKinetics.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void rubberSoulSolesSpringWithTheMasterworkBonus() {
    KineticsRubberSoul soul = learn(KineticsRubberSoul.class);
    double base = player.attributeBase(Attributes.BOUNCINESS);
    int raised = soul.getMaxLevel() + AdaptConfig.get().getMasterwork().getBonusLevels();
    adapt.awaitTicks(() -> Math.abs(player.attributeValue(Attributes.BOUNCINESS) - (base + soul.getBounciness(soul.getMaxLevel()))) < EPSILON, 5000L);

    masterwork();

    adapt.awaitTicks(() -> Math.abs(player.attributeValue(Attributes.BOUNCINESS) - (base + soul.getBounciness(raised))) < EPSILON, 5000L);
    assertThat(soul.getBounciness(raised)).isGreaterThan(soul.getBounciness(soul.getMaxLevel()));
  }

  private void masterwork() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillKinetics.ID).setLevel(100);
    owner.masterwork(SkillKinetics.ID);
  }

  private <A extends Adaptation<?>> A learn(Class<A> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("kinetics");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("kinetics").setAdaptation(adaptation, adaptation.getMaxLevel());
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }
}
