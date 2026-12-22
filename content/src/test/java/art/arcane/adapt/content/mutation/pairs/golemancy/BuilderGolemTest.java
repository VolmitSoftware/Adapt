package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.SimpleSkill;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemBody;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.content.golem.NodeType;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeContainer;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.engine.addon.GolemData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** A golem given a previewed template builds it from its home chest and Deposit Nodes, keeping the site loaded. */
class BuilderGolemTest extends GolemAbilityTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;

  @Override
  Class<? extends SimpleSkill<?>> partnerSkill() {
    return SkillArchitect.class;
  }

  @Override
  String partner() {
    return "architect";
  }

  @Override
  AbilitySlot slot() {
    return AbilitySlot.FIRST;
  }

  @BeforeEach
  void declareRoster() {
    GolemData.declare();
  }

  @Test
  void theGolemBuildsTheStampFromItsHomeChestAtLevelOne() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    FakeContainer chest = rig.homeChest(golem, 8, 8);
    chest.addItem(new FakeItem(STONE, 10));

    order(golem);
    bench.advance(40);

    assertThat(bench.placed(STONE, row())).isEqualTo(3);
    assertThat(chest.containsAtLeast(new FakeItem(STONE, 1), 7)).isTrue();
    assertThat(chest.containsAtLeast(new FakeItem(STONE, 1), 8)).isFalse();
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void theLevelsRaiseRateCapAndCrew() {
    learnWithUpgrades(1);
    BuilderGolem builder = handler(BuilderGolem.class);

    assertThat(builder.perSecond(1)).isEqualTo(8D);
    assertThat(builder.perSecond(3)).isEqualTo(32D);
    assertThat(builder.maxBlocks(1)).isEqualTo(4_096);
    assertThat(builder.maxBlocks(3)).isEqualTo(16_384);
    assertThat(builder.helpers(1)).isEqualTo(1);
    assertThat(builder.helpers(3)).isEqualTo(3);
  }

  @Test
  void theJobPaysFromADepositNodeInAnUnloadedChunkThroughAShortTicket() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    InventoryRef node = depositNode(40, 40);
    node.addItem(new FakeItem(STONE, 10));
    bench.world.unloadChunk(2, 2);

    order(golem);
    bench.advance(40);

    assertThat(bench.placed(STONE, row())).isEqualTo(3);
    assertThat(node.containsAtLeast(new FakeItem(STONE, 1), 7)).isTrue();
    assertThat(node.containsAtLeast(new FakeItem(STONE, 1), 8)).isFalse();
    assertThat(bench.world.chunkTickets()).doesNotContain(new ChunkPos(2, 2));
  }

  @Test
  void anOwnerFarAwayKeepsTheFootprintTicketedAndTheBlocksGoingDown() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    rig.homeChest(golem, 8, 8).addItem(new FakeItem(STONE, 10));

    order(golem);
    bench.player.moveTo(new Loc(bench.world, 500.5D, Y, 500.5D));
    bench.advance(3);
    boolean held = bench.world.chunkTickets().contains(new ChunkPos(0, 0))
        && bench.world.chunkTickets().contains(new ChunkPos(-1, 0));
    bench.advance(40);

    assertThat(held).isTrue();
    assertThat(bench.placed(STONE, row())).isEqualTo(3);
  }

  @Test
  void theTicketsGoWhenTheJobEndsAndWhenTheOwnerLogsOut() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    rig.homeChest(golem, 8, 8).addItem(new FakeItem(STONE, 10));
    order(golem);
    bench.advance(40);
    assertThat(bench.world.chunkTickets()).isEmpty();

    for (BlockRef block : row()) {
      block.setType(Id.minecraft("air"), false);
    }
    order(golem);
    bench.advance(2);
    assertThat(bench.world.chunkTickets()).isNotEmpty();
    bench.player.setOnline(false);
    bench.adapt.post(new PlayerQuitEvent(bench.player));

    assertThat(bench.world.chunkTickets()).isEmpty();
  }

  @Test
  void theShortfallReportTellsEmptyStorageFromUnreachableStorage() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    rig.homeChest(golem, 8, 8);
    order(golem);
    bench.advance(40);
    String emptyReport = bench.player.actionBars().getLast();

    registerNode(30, 30);
    order(golem);
    bench.advance(40);
    String unreachableReport = bench.player.actionBars().getLast();

    assertThat(bench.placed(STONE, row())).isZero();
    assertThat(emptyReport).contains("Out of: 3 stone").doesNotContain("Could not reach");
    assertThat(unreachableReport).contains("Could not reach storage for: 3 stone").doesNotContain("Out of");
  }

  @Test
  void aBlockInsideAClaimTheOwnerCannotBuildInIsSkipped() {
    learnWithUpgrades(1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    rig.homeChest(golem, 8, 8).addItem(new FakeItem(STONE, 10));
    BlockRef claimed = bench.world.blockAt(0, Y, 8);
    Protector claim = Claims.refusing(ProtectionCheck.BLOCK_PLACE, claimed);
    AdaptApi.protection().register(claim);
    try {
      order(golem);
      bench.advance(40);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(claimed.isAir()).isTrue();
    assertThat(bench.placed(STONE, row())).isEqualTo(2);
  }

  @Test
  void aSecondGolemClickedWithTheSameTemplateJoinsTheJob() {
    learnWithUpgrades(1);
    GolemRig.Golem lead = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    GolemRig.Golem helper = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 2.5D, 4.5D);
    rig.homeChest(lead, 8, 8).addItem(new FakeItem(STONE, 10));

    order(lead);
    bench.advance(5);
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, helper.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
    bench.advance(40);

    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("2 golems are on this job"));
    assertThat(bench.placed(STONE, row())).isEqualTo(3);
  }

  @Test
  void someoneElsesGolemTakesNoOrderAndNothingIsBuiltWithoutTheAbility() {
    mutateOnly();
    bench.upgrade("architect", Skyhook.class, 1);
    bench.upgrade("golemancy", Forgemaster.class, 1);
    GolemRig.Golem golem = rig.golem(GolemBody.IRON, GolemCoreType.GATHERER, 4.5D, 4.5D);
    rig.homeChest(golem, 8, 8).addItem(new FakeItem(STONE, 10));

    order(golem);
    bench.advance(40);

    assertThat(bench.placed(STONE, row())).isZero();
  }

  private void learnWithUpgrades(int level) {
    learn(level);
    bench.upgrade("architect", Skyhook.class, 1);
    bench.upgrade("golemancy", Forgemaster.class, 1);
  }

  private void order(GolemRig.Golem golem) {
    bench.world.set(10, Y, 10, "stone").set(11, Y, 10, "stone").set(12, Y, 10, "stone");
    MasonsTemplate.Data data = new MasonsTemplate.Data();
    data.pattern = ArchitectPattern.copy(bench.world, 10, Y, 10, 12, Y, 10);
    bench.world.set(10, Y, 10, "air").set(11, Y, 10, "air").set(12, Y, 10, "air");
    bench.player.holding(MasonsTemplate.find().create(data));
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), bench.world.blockAt(0, Y - 1, 8), BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
    bench.adapt.post(new PlayerInteractEntityEvent(bench.player, golem.mob(), Hand.MAIN_HAND, new Vec3(0D, 1D, 0D)));
  }

  private InventoryRef depositNode(int x, int z) {
    bench.world.set(x, Y, z, "chest");
    InventoryRef node = bench.world.blockAt(x, Y, z).container();
    registerNode(x, z);
    return node;
  }

  private void registerNode(int x, int z) {
    AdaptApi.players().find(bench.player.uuid()).orElseThrow().section(GolemRoster.section()).addNode(GolemRoster.NodeEntry.at(GolemAnchor.of(bench.world.uid(), x, Y, z),
        BlockFace.UP, NodeType.DEPOSIT));
  }

  private List<BlockRef> row() {
    return List.of(bench.world.blockAt(-1, Y, 8), bench.world.blockAt(0, Y, 8), bench.world.blockAt(1, Y, 8));
  }
}
