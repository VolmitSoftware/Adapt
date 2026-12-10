package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Mastery;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Plan;
import art.arcane.adapt.content.item.ChalkWandItem.Plane;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.engine.masterwork.Masteries;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.engine.xp.XP;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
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

class ArchitectMasteriesTest {
  private static final int Y = 44;
  private static final Id OAK = Id.minecraft("oak_planks");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id DIAMOND_BLOCK = Id.minecraft("diamond_block");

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
    PlayerSkillLine line = line();
    line.setXp(XP.getXpForLevel(20) + 1D);
    line.settleWithoutRewards();
    assertThat(SkillMasterworks.masterwork(profile.getData(), architect)).isEqualTo(SkillMasterworks.Result.MASTERWORKED);
    line.giveKnowledge(200L);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void architectDeclaresTwoMasteriesOverSixAdaptationsAndACapstone() {
    assertThat(architect.getMasteries()).extracting((Mastery mastery) -> mastery.id())
        .containsExactly(HighSteel.ID, SiteStores.ID);
    assertThat(architect.getMasteries()).allSatisfy((Mastery mastery) -> assertThat(mastery.members())
        .allMatch((Id member) -> architect.getAdaptations().stream()
            .anyMatch((Adaptation<?> adaptation) -> adaptation.getId().equals(member))));
    assertThat(architect.getMasteries().stream().mapToInt((Mastery mastery) -> mastery.members().size()).sum()).isEqualTo(6);
    assertThat(Masteries.perk(architect, Masteries.group(architect, HighSteel.ID))).contains("10 blocks");
    assertThat(Masteries.perk(architect, Masteries.group(architect, SiteStores.ID))).contains("whole connected row", "64 blocks");
    assertThat(Masteries.capstoneText(architect)).contains("24");
  }

  @Test
  void highSteelHoldsAScaffoldWhileItsOwnerStaysNearAndDissolvesItOnceTheyLeave() {
    buy(HighSteel.ID);
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    BlockRef spot = place(0, OAK);

    platform.scheduler().advance(20 * 130);
    assertThat(spot.type()).isEqualTo(OAK);

    player.moveTo(new Loc(world, 40.5D, Y + 1D, 40.5D));
    platform.scheduler().advance(60);

    assertThat(spot.isAir()).isTrue();
  }

  @Test
  void aScaffoldDissolvesOnItsTimerWithoutHighSteel() {
    learn(ArchitectScaffolder.ID, 1);
    player.setSneaking(true);
    BlockRef spot = place(0, OAK);

    platform.scheduler().advance(20 * 130);

    assertThat(spot.isAir()).isTrue();
  }

  @Test
  void highSteelHoldsAFoundationBlockWhileItsOwnerStaysNearAndClearsItOnceTheyLeave() {
    buy(HighSteel.ID);
    ArchitectTemporaryBlocks blocks = foundationBlocks();
    BlockRef spot = world.blockAt(2, Y, 2);

    assertThat(blocks.raise(player, spot, 40)).isTrue();
    platform.scheduler().advance(200);
    assertThat(spot.type()).isEqualTo(TINTED_GLASS);

    player.moveTo(new Loc(world, 40.5D, Y + 1D, 40.5D));
    platform.scheduler().advance(60);

    assertThat(spot.isAir()).isTrue();
  }

  @Test
  void aFoundationBlockClearsOnItsTimerWithoutHighSteel() {
    ArchitectTemporaryBlocks blocks = foundationBlocks();
    BlockRef spot = world.blockAt(2, Y, 2);

    assertThat(blocks.raise(player, spot, 40)).isTrue();
    platform.scheduler().advance(41);

    assertThat(spot.isAir()).isTrue();
  }

  @Test
  void siteStoresErasesAWholeConnectedRowOfMixedPlacementsAtOnce() {
    buy(SiteStores.ID);

    assertThat(leftAfterErasingTheEndOfAMixedRow()).isZero();
  }

  @Test
  void anEraseStopsAtADifferentBlockWithoutSiteStores() {
    assertThat(leftAfterErasingTheEndOfAMixedRow()).isEqualTo(2);
  }

  @Test
  void siteStoresLeavesBlocksItsOwnerDidNotPlace() {
    buy(SiteStores.ID);
    learn(ArchitectDemolition.ID, 1);
    world.set(1, Y, 0, "oak_planks");
    BlockRef end = place(0, OAK);

    adapt.post(new BlockBreakEvent(player, end, true, 0));

    assertThat(world.blockAt(1, Y, 0).type()).isEqualTo(OAK);
  }

  /** Places oak, diamond, oak in a row, erases the first, and returns how many of the other two still stand. */
  private int leftAfterErasingTheEndOfAMixedRow() {
    learn(ArchitectDemolition.ID, 1);
    BlockRef end = place(0, OAK);
    place(1, DIAMOND_BLOCK);
    place(2, OAK);

    adapt.post(new BlockBreakEvent(player, end, true, 0));

    int left = 0;
    for (int x = 1; x <= 2; x++) {
      if (!world.blockAt(x, Y, 0).type().equals(Id.minecraft("air"))) {
        left++;
      }
    }
    return left;
  }

  @Test
  void theCapstoneNeedsEveryMasteryAndWidensMasterPlanToTwentyFour() {
    SkillArchitect skill = (SkillArchitect) architect;
    WandData wand = rectangle(19);
    assertThat(Masteries.buyCapstone(profile.getData(), architect)).isEqualTo(Masteries.Purchase.MASTERIES_MISSING);
    assertThat(skill.masterPlan(player, wand)).isEmpty();

    buy(HighSteel.ID);
    buy(SiteStores.ID);
    assertThat(Masteries.buyCapstone(profile.getData(), architect)).isEqualTo(Masteries.Purchase.BOUGHT);

    assertThat(skill.masterPlan(player, wand)).hasSize(400);
    assertThat(skill.masterPlan(player, rectangle(24))).isEmpty();
  }

  private ArchitectTemporaryBlocks foundationBlocks() {
    ArchitectFoundation foundation = (ArchitectFoundation) registry.getAdaptation(ArchitectFoundation.ID);
    return new ArchitectTemporaryBlocks(foundation, "high-steel-test", (BlockRef block) -> {
    });
  }

  private WandData rectangle(int span) {
    ItemRef wand = ChalkWandItem.create(Mode.CUBE);
    ChalkWandItem.writePlan(wand, new Plan(world.uid(), List.of(new Point(2, Y, 2), new Point(2 + span, Y, 2 + span)), Plane.XZ));
    return ChalkWandItem.read(wand);
  }

  private void buy(Id mastery) {
    assertThat(Masteries.buy(profile.getData(), architect, Masteries.group(architect, mastery))).isEqualTo(Masteries.Purchase.BOUGHT);
  }

  private PlayerSkillLine line() {
    return profile.getData().getSkillLine("architect");
  }

  @SuppressWarnings("unchecked")
  private <A> A learn(Id id, int level) {
    Object adaptation = registry.getAdaptation(id);
    line().setAdaptation((Adaptation<?>) adaptation, level);
    return (A) adaptation;
  }

  private BlockRef place(int x, Id type) {
    world.set(x, Y - 1, 0, "stone");
    world.set(new BlockPos(x, Y, 0), new FakeBlockState(type));
    BlockRef spot = world.blockAt(x, Y, 0);
    ItemRef item = new FakeItem(type, 1);
    player.holding(item);
    adapt.post(new BlockPlaceEvent(player, spot, FakeBlockState.of("air"), world.blockAt(x, Y - 1, 0), item.copy(),
        Hand.MAIN_HAND));
    player.holding(FakeItem.empty());
    return spot;
  }
}
