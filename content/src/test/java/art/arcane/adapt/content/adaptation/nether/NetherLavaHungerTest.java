package art.arcane.adapt.content.adaptation.nether;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.world.Environment;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A stride refused for want of food says so once, instead of dropping the player into the lava without a word. */
class NetherLavaHungerTest {
  @TempDir
  Path data;

  private TestAdapt adapt;
  private FakePlayer player;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    FakeWorld world = platform.world();
    world.environment(Environment.NETHER, 1L);
    player = platform.player("Strider", 0.5D, 61D, 0.5D);
    world.set(new BlockPos(0, 60, 0), FakeBlockState.of("lava"));
    adapt = TestAdapt.start(platform, List.of(SkillNether.class));
    profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("nether");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof NetherLavaWalker) {
        profile.getData().getSkillLine("nether").setAdaptation(adaptation, 1);
      }
    }
  }

  @AfterEach
  void stop() {
    adapt.close();
  }

  @Test
  void aStrideRefusedForFoodSaysSoOnce() {
    player.setFoodLevel(0);

    step();
    step();

    assertThat(player.actionBars()).hasSize(1);
  }

  @Test
  void aFedStrideSaysNothing() {
    player.setFoodLevel(20);

    step();

    assertThat(player.actionBars()).isEmpty();
  }

  private void step() {
    adapt.post(new PlayerMoveEvent(player, player.location(), player.location().add(0.2D, 0D, 0D)));
  }
}
