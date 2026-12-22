package art.arcane.adapt.content.adaptation.herbalism;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpEarnings;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Herbalism XP and rewards pay only for real growth and real composting, never for placing or flipping blocks. */
class HerbalismFarmXpTest {
  /** The usage baseline XP the engine adds to an adaptation's first use at level 1. */
  private static final double USE_BASELINE = 0.8D;

  @TempDir
  Path data;

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private SkillRegistry registry;
  private WorldDataPort previousWorldData;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Grower", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillHerbalism.class));
    profile = adapt.join(player);
    registry = adapt.core().getAdaptServer().getSkillRegistry();
    previousWorldData = AdaptPorts.get(WorldDataPort.class, null);
    AdaptPorts.install(WorldDataPort.class, new Placements());
  }

  @AfterEach
  void stop() {
    if (previousWorldData == null) {
      AdaptPorts.uninstall(WorldDataPort.class);
    } else {
      AdaptPorts.install(WorldDataPort.class, previousWorldData);
    }
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void aFullComposterEmptiesWhenTheCascadePaysAndCannotPayAgainForOneSeed() {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);
    cascade.getConfig().valuableChanceBase = 1;
    cascade.getConfig().valuableChanceFactor = 0;
    cascade.getConfig().maxValuableChance = 1;
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    BlockPos composter = composter("8");
    player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 1));
    player.setSneaking(true);

    click(composter);

    assertThat(level(composter)).isEqualTo("0");
    int rewardsAfterPayout = platform.world().items().size();
    assertThat(rewardsAfterPayout).isPositive();

    player.setCooldown(Id.minecraft("composter"), 0);
    player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 1));
    click(composter);

    assertThat(level(composter)).isEqualTo("1");
    assertThat(platform.world().items()).hasSize(rewardsAfterPayout);
  }

  @Test
  void aPartlyFilledComposterPaysNoBaseBoneMealOrValuables() {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);
    cascade.getConfig().valuableChanceBase = 1;
    cascade.getConfig().valuableChanceFactor = 0;
    cascade.getConfig().maxValuableChance = 1;
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    BlockPos composter = composter("2");
    player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 1));
    player.setSneaking(true);

    click(composter);

    assertThat(level(composter)).isEqualTo("3");
    assertThat(platform.world().items()).isEmpty();
  }

  @Test
  void onlyVanillaCompostablesGoIntoTheComposter() {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);

    for (String kept : List.of("mossy_cobblestone", "mossy_stone_brick_wall", "flower_pot", "flower_banner_pattern",
        "mushroom_stew", "poisonous_potato", "bamboo", "bread", "hay_block", "pumpkin_pie")) {
      assertThat(cascade.isCompostable(Id.minecraft(kept))).as(kept).isFalse();
    }
    for (String eaten : List.of("wheat_seeds", "oak_leaves", "poppy", "dried_kelp_block", "red_mushroom", "moss_block",
        "vine", "crimson_roots", "big_dripleaf", "short_grass", "wheat", "sweet_berries")) {
      assertThat(cascade.isCompostable(Id.minecraft(eaten))).as(eaten).isTrue();
    }
  }

  @Test
  void theCascadeNeverRaisesTheAgeOfVinesOrChorus() {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    BlockPos composter = composter("0");
    platform.world().set(new BlockPos(2, 61, 2), FakeBlockState.of("chorus_flower").with("age", "0"));
    platform.world().set(new BlockPos(3, 61, 3), FakeBlockState.of("twisting_vines").with("age", "0"));
    platform.world().set(new BlockPos(4, 61, 4), FakeBlockState.of("kelp").with("age", "0"));
    player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 32));
    player.setSneaking(true);

    click(composter);

    assertThat(platform.world().blockAt(2, 61, 2).state().age()).isZero();
    assertThat(platform.world().blockAt(3, 61, 3).state().age()).isZero();
    assertThat(platform.world().blockAt(4, 61, 4).state().age()).isZero();
  }

  private Id leafAfterCascade(boolean placed) {
    HerbalismCompostCascade cascade = learn(HerbalismCompostCascade.class, 1);
    cascade.getConfig().consumeLeaves = true;
    cascade.getConfig().fillChanceBase = 1;
    cascade.getConfig().maxFillChance = 1;
    BlockPos composter = composter("0");
    platform.world().set(new BlockPos(2, 61, 2), FakeBlockState.of("oak_leaves"));
    BlockRef leaf = platform.world().blockAt(2, 61, 2);
    if (placed) {
      XpProvenance.recordPlacement(leaf, null);
    }
    player.inventory().setItem(9, new FakeItem(Id.minecraft("wheat_seeds"), 1));
    player.setSneaking(true);

    click(composter);

    return platform.world().blockAt(2, 61, 2).type();
  }

  @Test
  void theCascadeLeavesPlacedLeavesAlone() {
    assertThat(leafAfterCascade(true)).isEqualTo(Id.minecraft("oak_leaves"));
  }

  @Test
  void theCascadeCompostsNaturalLeaves() {
    assertThat(leafAfterCascade(false)).isEqualTo(Id.minecraft("air"));
  }

  @Test
  void placingOrBreakingVinesKelpOrPlacedPropagulesPaysNoHarvestXp() {
    for (String plant : List.of("twisting_vines", "weeping_vines", "cave_vines", "kelp", "mangrove_propagule")) {
      BlockPos at = new BlockPos(5, 61, 5);
      platform.world().set(at, FakeBlockState.of(plant).with("age", "6"));
      BlockRef block = platform.world().blockAt(5, 61, 5);
      adapt.post(new BlockPlaceEvent(player, block, FakeBlockState.of("air"), platform.world().blockAt(5, 60, 5),
          FakeItem.of(plant), Hand.MAIN_HAND));
      adapt.post(new BlockBreakEvent(player, block, true, 0));
    }

    assertThat(skillXp()).isZero();
  }

  @Test
  void breakingARipeCropStillPaysHarvestXp() {
    platform.world().set(new BlockPos(5, 61, 5), FakeBlockState.of("wheat").with("age", "7"));

    adapt.post(new BlockBreakEvent(player, platform.world().blockAt(5, 61, 5), true, 0));

    assertThat(skillXp()).isPositive();
  }

  @Test
  void replantPaysTheBoneMealShareOfAPlainBreak() {
    HerbalismReplant replant = learn(HerbalismReplant.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    platform.world().set(new BlockPos(2, 61, 2), FakeBlockState.of("wheat").with("age", "7"));
    SkillHerbalism.Config skill = (SkillHerbalism.Config) replant.getSkill().getConfig();
    double full = skill.harvestPerAgeXP * 7;

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isBonemealed(any(BlockRef.class))).thenReturn(true);
      player.setSneaking(false);
      click(new BlockPos(2, 61, 2));
    }

    assertThat(XpPaid.by(profile, replant)).isCloseTo((full * 0.5D) + USE_BASELINE, within(0.001D));
  }

  @Test
  void resowingSeedlingsThatWereWashedOrPunchedAwayPaysNothing() {
    HerbalismSeedSower sower = learn(HerbalismSeedSower.class, 1);
    platform.world().set(new BlockPos(0, 60, 3), FakeBlockState.of("farmland"));
    player.holding(new FakeItem(Id.minecraft("wheat_seeds"), 64));
    player.setSneaking(true);

    click(new BlockPos(0, 60, 3));
    double firstSow = XpPaid.by(profile, sower);
    assertThat(firstSow).isPositive();
    assertThat(platform.world().blockAt(0, 61, 3).type()).isEqualTo(Id.minecraft("wheat"));

    platform.world().set(new BlockPos(0, 61, 3), FakeBlockState.of("air"));
    player.setCooldown(Id.minecraft("wheat_seeds"), 0);
    click(new BlockPos(0, 60, 3));
    assertThat(XpPaid.by(profile, sower)).isEqualTo(firstSow);

    BlockRef seedling = platform.world().blockAt(0, 61, 3);
    adapt.post(new BlockBreakEvent(player, seedling, true, 0));
    platform.world().set(new BlockPos(0, 61, 3), FakeBlockState.of("air"));
    player.setCooldown(Id.minecraft("wheat_seeds"), 0);
    click(new BlockPos(0, 60, 3));
    assertThat(platform.world().blockAt(0, 61, 3).type()).isEqualTo(Id.minecraft("wheat"));
    assertThat(XpPaid.by(profile, sower)).isEqualTo(firstSow);
  }

  @Test
  void hoeCatchesFromAPlacedHayBalePayNoXp() {
    HerbalismDropToInventory pickup = learn(HerbalismDropToInventory.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    BlockPos at = new BlockPos(2, 61, 2);
    platform.world().set(at, FakeBlockState.of("hay_block"));
    BlockRef hay = platform.world().blockAt(2, 61, 2);
    adapt.post(new BlockPlaceEvent(player, hay, FakeBlockState.of("air"), platform.world().blockAt(2, 60, 2),
        FakeItem.of("hay_block"), Hand.MAIN_HAND));
    adapt.post(new BlockBreakEvent(player, hay, true, 0));
    platform.world().set(at, FakeBlockState.of("air"));

    drop(hay, FakeBlockState.of("hay_block"), "hay_block");

    assertThat(player.inventory().contains(Id.minecraft("hay_block"), 1)).isTrue();
    assertThat(XpPaid.by(profile, pickup)).isZero();
  }

  @Test
  void hoeCatchesFromARipeCropStillPayXp() {
    HerbalismDropToInventory pickup = learn(HerbalismDropToInventory.class, 1);
    player.holding(FakeItem.tool("iron_hoe", 250));
    BlockPos at = new BlockPos(2, 61, 2);
    platform.world().set(at, FakeBlockState.of("wheat").with("age", "0"));
    BlockRef crop = platform.world().blockAt(2, 61, 2);
    adapt.post(new BlockPlaceEvent(player, crop, FakeBlockState.of("air"), platform.world().blockAt(2, 60, 2),
        FakeItem.of("wheat_seeds"), Hand.MAIN_HAND));
    adapt.post(new BlockBreakEvent(player, crop, true, 0));
    platform.world().set(at, FakeBlockState.of("air"));

    drop(crop, FakeBlockState.of("wheat").with("age", "7"), "wheat");

    assertThat(XpPaid.by(profile, pickup)).isPositive();
  }

  private void drop(BlockRef block, BlockStateRef broken, String item) {
    FakeItemEntity entity = platform.world().add(new FakeItemEntity(new Loc(platform.world(), 2.5D, 61D, 2.5D),
        FakeItem.of(item)));
    adapt.post(new BlockDropItemEvent(player, block, broken, List.<ItemEntityRef>of(entity)));
  }

  /** Remembers block placements, so blocks placed in a test read as player-placed. */
  private static final class Placements implements WorldDataPort {
    private final Map<BlockPos, Placement> placements = new ConcurrentHashMap<>();

    @Override
    public double reportEarnings(BlockRef block) {
      return 1D;
    }

    @Override
    public double getEarningsMultiplier(BlockRef block) {
      return 1D;
    }

    @Override
    public Placement placement(BlockRef block) {
      return placements.get(block.pos());
    }

    @Override
    public void setPlacement(BlockRef block, Placement placement) {
      placements.put(block.pos(), placement);
    }

    @Override
    public void clearPlacement(BlockRef block) {
      placements.remove(block.pos());
    }

    @Override
    public UUID blockOwner(BlockRef block) {
      return null;
    }

    @Override
    public void setBlockOwner(BlockRef block, UUID owner) {
    }
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    for (Adaptation<?> adaptation : registry.getSkill("herbalism").getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("herbalism").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("no " + type.getSimpleName());
  }

  /** Harvest XP the skill itself asked to pay, before freshness and pooling. */
  private double skillXp() {
    double requested = 0D;
    for (XpEarnings.SourceSnapshot source : profile.getData().getXpEarnings().snapshot()) {
      if (source.source().contains("herbalism:harvest")) {
        requested += source.requested();
      }
    }
    return requested;
  }

  private BlockPos composter(String level) {
    BlockPos at = new BlockPos(1, 61, 1);
    platform.world().set(at, FakeBlockState.of("composter").with("level", level));
    return at;
  }

  private String level(BlockPos at) {
    return platform.world().blockAt(at.x(), at.y(), at.z()).state().property("level");
  }

  private void click(BlockPos at) {
    BlockRef block = platform.world().blockAt(at.x(), at.y(), at.z());
    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.UP, block.center().position(), UseResult.DEFAULT,
        UseResult.DEFAULT));
  }
}
