package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockProbe;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.FakeWorld;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockStatic;

/**
 * A cascade settles inside the click: what it takes, pays and cancels is final when the event returns. Each case runs
 * with every block read and with a probe that rules blocks out, and must end the same.
 */
class HerbalismCascadeClickTest {
  private static final Id COMPOSTER = Id.minecraft("composter");
  private static final Id SEEDS = Id.minecraft("wheat_seeds");
  private static final BlockPos AT = new BlockPos(1, 61, 1);

  @TempDir
  Path data;
  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private HerbalismCompostCascade cascade;
  private boolean probed;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    player = learner("Grower");
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    composter(0);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void theOnlyAllowedCropAtTheEndOfTheSweepStillDecidesTheClick(boolean probed) {
    this.probed = probed;
    int reach = (int) Math.floor(cascade.getRadius(1));
    int last = AT.x() + reach;
    for (int x = AT.x() - reach; x <= last; x++) {
      if (x != AT.x()) {
        crop(x, AT.z(), 7);
      }
    }
    Protector claims = refusing(last);
    AdaptApi.protection().register(claims);
    try {
      assertThat(click(player).isCancelled()).isTrue();
    } finally {
      AdaptApi.protection().unregister(claims);
    }

    assertThat(age(last, AT.z())).isZero();
    for (int x = AT.x() - reach; x < last; x++) {
      if (x != AT.x()) {
        assertThat(age(x, AT.z())).as("crop at %d", x).isEqualTo(7);
      }
    }
    assertThat(level()).isEqualTo(1);
    assertThat(player.hasCooldown(COMPOSTER)).isTrue();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aFieldWithOnlyRefusedCropsLeavesTheClickToVanilla(boolean probed) {
    this.probed = probed;
    crop(3, 1, 7);
    crop(-3, 1, 7);
    Protector claims = refusing(Integer.MAX_VALUE);
    AdaptApi.protection().register(claims);
    try {
      assertThat(click(player).isCancelled()).isFalse();
    } finally {
      AdaptApi.protection().unregister(claims);
    }

    assertThat(age(3, 1)).isEqualTo(7);
    assertThat(age(-3, 1)).isEqualTo(7);
    assertThat(level()).isZero();
    assertThat(player.hasCooldown(COMPOSTER)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void twoPlayersAtOneComposterHarvestAndPayForEachCropOnce(boolean probed) {
    this.probed = probed;
    for (int x = 2; x <= 6; x++) {
      crop(x, 1, 7);
    }
    FakePlayer second = learner("Second");

    assertThat(click(player).isCancelled()).isTrue();
    assertThat(level()).isEqualTo(5);
    int dropped = world.items().size();
    assertThat(click(second).isCancelled()).isFalse();

    assertThat(level()).isEqualTo(5);
    assertThat(world.items()).hasSize(dropped);
    assertThat(second.hasCooldown(COMPOSTER)).isFalse();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aComposterFilledBetweenTwoClicksKeepsWhatTheHopperAdded(boolean probed) {
    this.probed = probed;
    seeds(player, 1);
    click(player);
    assertThat(level()).isEqualTo(1);

    composter(5);
    player.setCooldown(COMPOSTER, 0);
    seeds(player, 1);
    click(player);

    assertThat(level()).isEqualTo(6);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void nothingIsTakenOrPaidAfterThePlayerLeaves(boolean probed) {
    this.probed = probed;
    crop(3, 1, 7);
    seeds(player, 4);
    click(player);
    int level = level();
    int dropped = world.items().size();
    crop(4, 1, 7);

    adapt.post(new PlayerQuitEvent(player));
    player.setOnline(false);
    platform.scheduler().advance(200);

    assertThat(level()).isEqualTo(level).isEqualTo(5);
    assertThat(world.items()).hasSize(dropped);
    assertThat(age(4, 1)).isEqualTo(7);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void aMasterworkedCascadeGrowsEveryYoungCropOneStage(boolean probed) {
    this.probed = probed;
    PlayerSkillLine line = profile.getData().getSkillLine("herbalism");
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), cascade.getSkill()))
        .isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.setAdaptation(cascade, 1);
    for (int x = 2; x <= 5; x++) {
      crop(x, 1, x);
    }
    seeds(player, 1);

    assertThat(click(player).isCancelled()).isTrue();

    for (int x = 2; x <= 5; x++) {
      assertThat(age(x, 1)).as("crop at %d", x).isEqualTo(x + 1);
    }
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void theReserveKeepsEightOfAStack(boolean probed) {
    this.probed = probed;
    assertThat(PlayerPreferences.set(cascade, profile, HerbalismCompostCascade.RESERVE, CommonPreferences.Toggle.ON)).isTrue();
    seeds(player, 10);

    assertThat(click(player).isCancelled()).isTrue();

    assertThat(player.inventory().item(9).amount()).isEqualTo(8);
    assertThat(level()).isEqualTo(2);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void onlyTheChosenMaterialIsHarvested(boolean probed) {
    this.probed = probed;
    assertThat(PlayerPreferences.set(cascade, profile, HerbalismCompostCascade.MATERIALS, HerbalismPreferences.Materials.WHEAT))
        .isTrue();
    crop(3, 1, 7);
    world.set(new BlockPos(4, AT.y(), 1), FakeBlockState.of("beetroots").with("age", "7"));

    assertThat(click(player).isCancelled()).isTrue();

    assertThat(age(3, 1)).isZero();
    assertThat(age(4, 1)).isEqualTo(7);
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void leavesAreCompostedOnlyWhereTheServerAllowsIt(boolean probed) {
    this.probed = probed;
    BlockPos leaf = new BlockPos(3, AT.y(), 1);
    world.set(leaf, FakeBlockState.of("oak_leaves"));

    assertThat(click(player).isCancelled()).isFalse();
    assertThat(world.blockAt(leaf).type()).isEqualTo(Id.minecraft("oak_leaves"));

    platform.scheduler().advance(8);
    cascade.getConfig().consumeLeaves = true;
    assertThat(click(player).isCancelled()).isTrue();
    assertThat(world.blockAt(leaf).isAir()).isTrue();
  }

  private FakePlayer learner(String name) {
    FakePlayer joined = platform.player(name, 0.5D, 61D, 0.5D);
    profile = adapt.join(joined);
    for (Adaptation<?> adaptation : adapt.core().getAdaptServer().getSkillRegistry().getSkill("herbalism").getAdaptations()) {
      if (adaptation instanceof HerbalismCompostCascade found) {
        cascade = found;
        profile.getData().getSkillLine("herbalism").setAdaptation(found, 1);
      }
    }
    joined.setSneaking(true);
    return joined;
  }

  private PlayerInteractEvent click(FakePlayer by) {
    BlockRef block = world.blockAt(AT);
    PlayerInteractEvent event = new PlayerInteractEvent(by, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        by.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT, UseResult.DEFAULT);
    if (!probed) {
      return adapt.post(event);
    }
    try (MockedStatic<BlockProbe> probes = mockStatic(BlockProbe.class)) {
      probes.when(() -> BlockProbe.of(any(), any()))
          .thenAnswer(call -> new FakeProbe(call.getArgument(0), call.getArgument(1)));
      return adapt.post(event);
    }
  }

  private void seeds(FakePlayer to, int amount) {
    to.inventory().setItem(9, new FakeItem(SEEDS, amount));
  }

  private void composter(int level) {
    world.set(AT, FakeBlockState.of("composter").with("level", Integer.toString(level)));
  }

  private int level() {
    return Integer.parseInt(world.blockAt(AT).state().property("level"));
  }

  private void crop(int x, int z, int age) {
    world.set(new BlockPos(x, AT.y(), z), FakeBlockState.of("wheat").with("age", Integer.toString(age)));
  }

  private int age(int x, int z) {
    return world.blockAt(x, AT.y(), z).state().age();
  }

  /** Refuses breaking every block except those at {@code allowedX}. */
  private static Protector refusing(int allowedX) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() == allowedX;
      }
    };
  }
}
