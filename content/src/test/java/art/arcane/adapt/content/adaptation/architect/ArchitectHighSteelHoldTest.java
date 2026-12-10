package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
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

/** High Steel keeps a temporary block standing past its timer only up to the configured cap. */
class ArchitectHighSteelHoldTest {
  private static final int Y = 44;
  private static final int CAP_TICKS = 300 * 20;
  private static final Id OAK = Id.minecraft("oak_planks");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private Skill<?> architect;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Builder", 0.5D, Y + 1D, 3.5D);
    adapt = TestAdapt.start(platform, List.of(SkillArchitect.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    architect = registry.getSkill("architect");
    PlayerSkillLine line = profile.getData().getSkillLine("architect");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), architect)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
    assertThat(Masteries.buy(profile.getData(), architect, Masteries.group(architect, HighSteel.ID)))
        .isEqualTo(Masteries.Purchase.BOUGHT);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aHeldFoundationBlockClearsOnceTheHoldCapRunsOutEvenWithItsOwnerBeside() {
    ArchitectFoundation foundation = (ArchitectFoundation) registry.getAdaptation(ArchitectFoundation.ID);
    ArchitectTemporaryBlocks blocks = new ArchitectTemporaryBlocks(foundation, "high-steel-cap-test", (BlockRef block) -> {
    });
    BlockRef spot = world.blockAt(2, Y, 2);

    assertThat(blocks.raise(player, spot, 40)).isTrue();
    platform.scheduler().advance(40 + CAP_TICKS - 40);
    assertThat(spot.type()).isEqualTo(TINTED_GLASS);
    platform.scheduler().advance(80);

    assertThat(spot.isAir()).isTrue();
    assertThat(TemporaryBlocks.isHeld(spot)).isFalse();
  }

  @Test
  void aHeldScaffoldDissolvesOnceTheHoldCapRunsOutEvenWithItsOwnerBeside() {
    Object scaffolder = registry.getAdaptation(ArchitectScaffolder.ID);
    profile.getData().getSkillLine("architect").setAdaptation((Adaptation<?>) scaffolder, 1);
    player.setSneaking(true);
    world.set(0, Y - 1, 0, "stone");
    world.set(new BlockPos(0, Y, 0), new FakeBlockState(OAK));
    BlockRef spot = world.blockAt(0, Y, 0);
    FakeItem planks = new FakeItem(OAK, 1);
    player.holding(planks);
    adapt.post(new BlockPlaceEvent(player, spot, FakeBlockState.of("air"), world.blockAt(0, Y - 1, 0), planks.copy(),
        Hand.MAIN_HAND));
    player.holding(FakeItem.empty());

    platform.scheduler().advance(20 * 30 + CAP_TICKS + 40);

    assertThat(spot.isAir()).isTrue();
  }
}
