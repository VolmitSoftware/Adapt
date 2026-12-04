package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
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

/** A masterworked foundation lays the glass of its active level, the learned level plus the bonus. */
class ArchitectFoundationMasterworkTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private ArchitectFoundation foundation;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Builder", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
    foundation = (ArchitectFoundation) adapt.core().getAdaptServer().getSkillRegistry()
        .getAdaptation(ArchitectFoundation.ID);
    profile.getData().getSkillLine("architect").setAdaptation(foundation, foundation.getMaxLevel());
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void anUnmasterworkedFoundationLaysItsMaxLevelGlass() {
    assertThat(sneakPower()).isEqualTo(foundation.getBlockPower(1D));
  }

  @Test
  void aMasterworkedFoundationLaysTheBonusLevelsGlass() {
    profile.getData().addMasterwork(SkillArchitect.ID);
    int bonus = AdaptConfig.get().getMasterwork().getBonusLevels();

    int power = sneakPower();

    assertThat(power).isEqualTo(foundation.getBlockPower(foundation.getLevelPercent(foundation.getMaxLevel() + bonus)));
    assertThat(power).isGreaterThan(foundation.getBlockPower(1D));
  }

  private int sneakPower() {
    platform.world().set(0, 60, 0, "stone");
    player.setSneaking(true);
    adapt.post(new PlayerToggleSneakEvent(player, true));
    platform.scheduler().advance(1);
    return foundation.blockPower.getOrDefault(player.uuid(), 0);
  }
}
