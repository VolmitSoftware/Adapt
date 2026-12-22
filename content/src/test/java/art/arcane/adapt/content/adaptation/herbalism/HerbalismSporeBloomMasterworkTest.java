package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.BlockPos;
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
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.longThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** A masterworked Spore Bloom pays the same food and mushroom, converts the same ground, and spreads twice as fast. */
class HerbalismSporeBloomMasterworkTest {
  private static final int Y = 60;
  private static final int SPAN = 18;
  private static final int PLAIN_X = 0;
  private static final int MASTER_X = 100;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private TestAdapt adapt;
  private FakePlayer plain;
  private FakePlayer master;
  private Skill<?> herbalism;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    plain = platform.player("Plain", PLAIN_X + 0.5D, Y + 1D, 0.5D);
    master = platform.player("Master", MASTER_X + 0.5D, Y + 1D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    herbalism = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("herbalism");
    AdaptPlayer plainProfile = prepare(plain, PLAIN_X);
    AdaptPlayer masterProfile = prepare(master, MASTER_X);
    PlayerSkillLine line = masterProfile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(masterProfile.getData(), herbalism)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    HerbalismSporeBloom bloom = (HerbalismSporeBloom) herbalism.getAdaptations().stream()
        .filter(HerbalismSporeBloom.class::isInstance).findFirst().orElseThrow();
    int masterLevel = bloom.getActiveLevel(master);
    plainProfile.getData().getSkillLine("herbalism").setAdaptation(bloom, masterLevel);
    assertThat(bloom.getActiveLevel(plain)).describedAs("both bloom at the same level").isEqualTo(masterLevel);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aMasterworkedBloomPaysTheSameFoodAndSpores() {
    bloom(plain, PLAIN_X);
    bloom(master, MASTER_X);
    platform.scheduler().advance(400);

    assertThat(plain.foodLevel()).isLessThan(20);
    assertThat(master.foodLevel()).isEqualTo(plain.foodLevel());
    assertThat(master.inventory().mainHand().amount()).isEqualTo(plain.inventory().mainHand().amount());
  }

  @Test
  void aMasterworkedBloomSpreadsTwiceAsFastOverTheSameGround() {
    bloom(plain, PLAIN_X);
    bloom(master, MASTER_X);
    int plainFirstPulse = converted(PLAIN_X);
    int masterFirstPulse = converted(MASTER_X);

    platform.scheduler().advance(400);

    assertThat(plainFirstPulse).isPositive();
    assertThat(masterFirstPulse).isEqualTo(2 * plainFirstPulse + 1);
    assertThat(converted(MASTER_X)).isEqualTo(converted(PLAIN_X));
  }

  @Test
  void aBloomStartsTheHudCooldown() {
    try (MockedStatic<HudStatus> hud = mockStatic(HudStatus.class, CALLS_REAL_METHODS)) {
      bloom(plain, PLAIN_X);

      hud.verify(() -> HudStatus.cooldown(eq(plain), any(HerbalismSporeBloom.class), longThat((Long ms) -> ms > 0L)));
    }
  }

  private AdaptPlayer prepare(FakePlayer player, int originX) {
    AdaptPlayer profile = adapt.join(player);
    player.setGameMode(GameMode.SURVIVAL);
    player.setFoodLevel(20);
    player.setSneaking(true);
    FakeItem spores = FakeItem.of("red_mushroom");
    spores.setAmount(16);
    player.holding(spores);
    for (Adaptation<?> adaptation : herbalism.getAdaptations()) {
      if (adaptation instanceof HerbalismSporeBloom) {
        profile.getData().getSkillLine("herbalism").setAdaptation(adaptation, 1);
      }
    }
    for (int x = -SPAN; x <= SPAN; x++) {
      for (int z = -SPAN; z <= SPAN; z++) {
        world.set(new BlockPos(originX + x, Y, z), FakeBlockState.of(x == 0 && z == 0 ? "mycelium" : "dirt"));
      }
    }
    return profile;
  }

  private void bloom(FakePlayer player, int originX) {
    adapt.post(new BlockPlaceEvent(player, world.blockAt(originX, Y + 1, 0), FakeBlockState.of("air"),
        world.blockAt(originX, Y, 0), player.inventory().mainHand(), Hand.MAIN_HAND));
  }

  private int converted(int originX) {
    int count = 0;
    for (int x = -SPAN; x <= SPAN; x++) {
      for (int z = -SPAN; z <= SPAN; z++) {
        if ((x != 0 || z != 0) && world.blockAt(originX + x, Y, z).type().path().equals("mycelium")) {
          count++;
        }
      }
    }
    return count;
  }
}
