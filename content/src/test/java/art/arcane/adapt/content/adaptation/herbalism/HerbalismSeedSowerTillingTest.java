package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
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

/** Masterworked Seed Sower tills bare ground only with a carried hoe, which wears one point per block tilled. */
class HerbalismSeedSowerTillingTest {
  private static final int Y = 60;

  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Sower", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    AdaptPlayer profile = adapt.join(player);
    Skill<?> herbalism = adapt.core().getAdaptServer().getSkillRegistry().getSkill("herbalism");
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), herbalism)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    HerbalismSeedSower sower = herbalism.getAdaptations().stream().filter(HerbalismSeedSower.class::isInstance)
        .map(HerbalismSeedSower.class::cast).findFirst().orElseThrow();
    line.setAdaptation(sower, 1);
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        world.set(new BlockPos(x, Y, z), FakeBlockState.of("dirt"));
      }
    }
    player.inventory().setItem(0, new FakeItem(Id.minecraft("wheat_seeds"), 16));
    player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void withoutAHoeBareDirtStaysUntilled() {
    sow();

    assertThat(farmland()).isZero();
    assertThat(player.inventory().item(0).amount()).isEqualTo(16);
  }

  @Test
  void aCarriedHoeWearsOnePointPerBlockTilled() {
    player.inventory().setItem(1, FakeItem.tool("iron_hoe", 250));

    sow();

    int tilled = farmland();
    assertThat(tilled).isPositive();
    assertThat(player.inventory().item(1).damage()).isEqualTo(tilled);
  }

  private void sow() {
    BlockRef origin = world.blockAt(0, Y, 0);
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), origin, BlockFace.UP, origin.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private int farmland() {
    int count = 0;
    for (int x = -1; x <= 1; x++) {
      for (int z = -1; z <= 1; z++) {
        count += world.blockAt(x, Y, z).type().path().equals("farmland") ? 1 : 0;
      }
    }
    return count;
  }
}
