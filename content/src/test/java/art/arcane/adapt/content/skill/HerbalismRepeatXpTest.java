package art.arcane.adapt.content.skill;

import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerShearEntityEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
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

/** Composting and shearing pay Herbalism XP at a limited rate, not once per click. */
class HerbalismRepeatXpTest {
  private static final BlockPos COMPOSTER = new BlockPos(1, 61, 1);

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Grower", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void fillingOneComposterQuicklyPaysForOneLevelOnly() {
    platform.world().set(COMPOSTER, FakeBlockState.of("composter").with("level", "0"));
    double first = 0D;
    for (int level = 1; level <= 7; level++) {
      raiseComposterTo(level);
      if (level == 1) {
        first = paid(":compost");
      }
    }

    assertThat(first).isPositive();
    assertThat(paid(":compost")).isEqualTo(first);
  }

  @Test
  void shearingTheSameSheepAgainSoonPaysNothing() {
    FakeLiving sheep = new FakeLiving(Id.minecraft("sheep"), new Loc(platform.world(), 2D, 61D, 0.5D));
    platform.world().add(sheep);
    platform.host().track(sheep);

    shear(sheep);
    double first = paid(":shear");
    shear(sheep);

    assertThat(first).isPositive();
    assertThat(paid(":shear")).isEqualTo(first);
  }

  private void raiseComposterTo(int level) {
    BlockRef block = platform.world().blockAt(COMPOSTER.x(), COMPOSTER.y(), COMPOSTER.z());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
    platform.world().set(COMPOSTER, FakeBlockState.of("composter").with("level", Integer.toString(level)));
    platform.scheduler().advance(1);
  }

  private void shear(FakeLiving sheep) {
    adapt.post(new PlayerShearEntityEvent(player, sheep, new FakeItem(Id.minecraft("shears"), 1), Hand.MAIN_HAND));
  }

  private double paid(String source) {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot snapshot : profile.getData().getXpEarnings().snapshot()) {
      if (snapshot.source().contains(source)) {
        requested += snapshot.requested();
      }
    }
    return requested;
  }
}
