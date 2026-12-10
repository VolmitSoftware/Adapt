package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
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

/** Replant's hoe wear and cooldown read the learned level, so a masterwork never makes a replant cost more. */
class HerbalismReplantWearTest {
  private static final Id WHEAT = Id.minecraft("wheat");
  private static final Id HOE = Id.minecraft("iron_hoe");

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private Adaptation<?> replant;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    platform.world().drops(WHEAT, List.of(new FakeItem(WHEAT, 1), new FakeItem(Id.minecraft("wheat_seeds"), 2)));
    player = platform.player("Farmer", 0.5D, 62D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    replant = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism").getAdaptations().stream()
        .filter((Adaptation<?> candidate) -> candidate.getId().equals(HerbalismReplant.ID))
        .findFirst().orElseThrow();
    profile.getData().getSkillLine("herbalism").setAdaptation(replant, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    platform.world().set(new BlockPos(2, 61, 0), FakeBlockState.of("wheat").with("age", "7"));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aPlainLevelOneReplantWearsTheHoeOnceWithTheLevelOneCooldown() {
    replantCrop();

    assertThat(player.inventory().mainHand().damage()).isEqualTo(1);
    assertThat(player.cooldownTicks(HOE)).isEqualTo(2);
  }

  @Test
  void aMasterworkedLevelOneReplantWearsAndCoolsDownAsLevelOne() {
    masterwork();
    assertThat(replant.getActiveLevel(player)).isEqualTo(2);

    replantCrop();

    assertThat(player.inventory().mainHand().damage()).isEqualTo(1);
    assertThat(player.cooldownTicks(HOE)).isEqualTo(2);
  }

  private void replantCrop() {
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), platform.world().blockAt(2, 61, 0), null, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
    assertThat(platform.world().blockAt(2, 61, 0).state().age()).isZero();
  }

  private void masterwork() {
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(),
        AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism")))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
  }
}
