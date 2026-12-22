package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.architect.ArchitectReach;
import art.arcane.adapt.content.adaptation.architect.ArchitectPattern;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.MasonsTemplate;
import art.arcane.adapt.content.mutation.signature.PrefabCrate;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.ItemCraftedEvent;
import art.arcane.adapt.platform.event.inventory.PrepareItemCraftEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Crafting leading Architect, third ability: Surveyor's Reach lets Architect tools aim 64 to 96 blocks away. */
class SurveyorsReachTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id OAK = Id.minecraft("oak_planks");
  private static final Id CRATE = PrefabCrate.TOOL_ID;
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private CraftingBench craft;
  private SignatureBench bench;

  @BeforeEach
  void start() {
    craft = new CraftingBench(data, SkillArchitect.class, "architect");
    bench = craft.bench;
  }

  @AfterEach
  void stop() {
    craft.close();
  }

  @Test
  void aChalkWandAimsSixtyFourBlocksAtLevelOne() {
    craft.ability(AbilitySlot.THIRD, 1, SurveyorsReach.class);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));

    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(64D);
  }

  @Test
  void theTopLevelAimsNinetySixBlocks() {
    craft.ability(AbilitySlot.THIRD, 3, SurveyorsReach.class);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));

    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(96D);
  }

  @Test
  void aMasonsTemplateAndABuildingBlockAimFarToo() {
    craft.ability(AbilitySlot.THIRD, 2, SurveyorsReach.class);
    bench.upgrade("architect", Skyhook.class, 1);

    bench.player.holding(template());
    double template = ArchitectReach.reach(bench.player, 5D);
    bench.player.holding(new FakeItem(STONE, 4));
    double block = ArchitectReach.reach(bench.player, 5D);

    assertThat(template).isEqualTo(80D);
    assertThat(block).isEqualTo(80D);
  }

  @Test
  void anythingElseInHandKeepsTheAimWhereItWas() {
    craft.ability(AbilitySlot.THIRD, 3, SurveyorsReach.class);
    bench.player.holding(FakeItem.of("iron_pickaxe"));

    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void withoutTheMutationTheAimIsUnchanged() {
    bench.player.holding(ChalkWandItem.create(Mode.LINE));

    assertThat(ArchitectReach.reach(bench.player, 5D)).isEqualTo(5D);
  }

  @Test
  void aBlockSixtyBlocksAwayIsAimedAtAtLevelOne() {
    craft.ability(AbilitySlot.THIRD, 1, SurveyorsReach.class);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    farBlock(60);

    assertThat(ArchitectReach.aimedHit(bench.player, ArchitectReach.reach(bench.player, 0D))).isNotNull();
  }

  @Test
  void aBlockNinetyBlocksAwayIsBeyondLevelOneAndWithinLevelThree() {
    craft.ability(AbilitySlot.THIRD, 1, SurveyorsReach.class);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    farBlock(90);

    assertThat(ArchitectReach.aimedHit(bench.player, ArchitectReach.reach(bench.player, 0D))).isNull();

    SurveyorsReach reach = bench.handler("crafting", "architect", AbilitySlot.THIRD, SurveyorsReach.class);
    bench.kit.learn("crafting", "architect", AbilitySlot.THIRD, 3);
    assertThat(reach.getActiveLevel(bench.player)).isEqualTo(3);
    assertThat(ArchitectReach.aimedHit(bench.player, ArchitectReach.reach(bench.player, 0D))).isNotNull();
  }

  @Test
  void aWandPointSetSixtyBlocksAwayTicksTheFarFace() {
    craft.ability(AbilitySlot.THIRD, 1, SurveyorsReach.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    farBlock(60);

    clickBlock(60);

    assertThat(bench.player.heardSounds().contains(Id.minecraft("block.stone.hit"))).isTrue();
  }

  @Test
  void aPointWithinArmsLengthDrawsNoFarMark() {
    craft.ability(AbilitySlot.THIRD, 1, SurveyorsReach.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    bench.player.setAttributeBase(Attributes.BLOCK_INTERACTION_RANGE, 4.5D);
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    bench.player.holding(wand);
    bench.world.set(0, Y + 1, 2, "stone");

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND, wand,
        bench.world.blockAt(0, Y + 1, 2), art.arcane.adapt.platform.value.BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(bench.player.heardSounds().contains(Id.minecraft("block.stone.hit"))).isFalse();
  }

  @Test
  void theBlockInteractionRangeIsNeverChanged() {
    craft.ability(AbilitySlot.THIRD, 3, SurveyorsReach.class);
    craft.learn("architect", "architect/chalk_line", 1, ArchitectChalkLine.class);
    bench.player.setAttributeBase(Attributes.BLOCK_INTERACTION_RANGE, 4.5D);

    farBlock(60);
    clickBlock(60);

    assertThat(bench.player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(4.5D);
  }

  @Test
  void aFillInAClaimSkipsTheProtectedCells() {
    craft.ability(AbilitySlot.THIRD, 3, SurveyorsReach.class);
    bench.upgrade("architect", MasterBuilder.class, 3);
    bench.player.holding(ChalkWandItem.create(Mode.LINE));
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    assertThat(chalk).isNotNull();
    assertThat(chalk.setGuide(bench.player, Mode.LINE, List.of(new BlockPos(0, Y, 60), new BlockPos(9, Y, 60)))).isTrue();
    bench.player.inventory().setOffHand(new FakeItem(STONE, 20));
    Protector claim = new DenyEastOf(4.5D);
    AdaptApi.protection().register(claim);
    try {
      bench.player.setSneaking(true);
      bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
          bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
      bench.player.setSneaking(false);
      bench.advance(80);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(bench.placed(STONE, cells(0, 4, Y, 60))).isEqualTo(5);
    assertThat(bench.placed(STONE, cells(5, 9, Y, 60))).isZero();
  }

  @Test
  void aPrefabCrateUnfoldsAtTheFarSpotTheLookRayMeets() {
    craft.ability(AbilitySlot.FIRST, 1, PrefabCrate.class);
    bench.kit.learn("crafting", "architect", AbilitySlot.THIRD, 1);
    bench.upgrade("architect", Skyhook.class, 1);
    bench.world.set(10, Y, 10, "stone").set(11, Y, 10, "stone").set(12, Y, 10, "oak_planks");
    bench.player.inventory().setItem(20, new FakeItem(STONE, 5));
    bench.player.inventory().setItem(21, new FakeItem(OAK, 5));
    ItemRef crate = packedCrate();
    bench.world.set(0, Y + 1, 50, "stone");
    bench.player.inventory().setHeldSlot(8);
    bench.player.inventory().setItem(8, crate);

    clickAir(InteractAction.RIGHT_CLICK_AIR);
    clickAir(InteractAction.RIGHT_CLICK_AIR);
    bench.advance(10);

    assertThat(bench.placed(STONE, cells(-1, 1, Y + 1, 49)) + bench.placed(OAK, cells(-1, 1, Y + 1, 49))).isEqualTo(3);
  }

  @Test
  void aPrefabCrateDoesNotUnfoldAtRangeWithoutTheAbility() {
    craft.ability(AbilitySlot.FIRST, 1, PrefabCrate.class);
    bench.upgrade("architect", Skyhook.class, 1);
    bench.world.set(10, Y, 10, "stone").set(11, Y, 10, "stone").set(12, Y, 10, "oak_planks");
    bench.player.inventory().setItem(20, new FakeItem(STONE, 5));
    bench.player.inventory().setItem(21, new FakeItem(OAK, 5));
    ItemRef crate = packedCrate();
    bench.world.set(0, Y + 1, 50, "stone");
    bench.player.inventory().setHeldSlot(8);
    bench.player.inventory().setItem(8, crate);

    clickAir(InteractAction.RIGHT_CLICK_AIR);
    clickAir(InteractAction.RIGHT_CLICK_AIR);
    bench.advance(10);

    assertThat(bench.placed(STONE, cells(-1, 1, Y + 1, 49)) + bench.placed(OAK, cells(-1, 1, Y + 1, 49))).isZero();
  }

  private ItemRef packedCrate() {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data pattern = new MasonsTemplate.Data();
    pattern.pattern = ArchitectPattern.copy(bench.world, 10, Y, 10, 12, Y, 10);
    List<ItemRef> matrix = List.of(tool.create(pattern), FakeItem.of("chest"));
    bench.adapt.post(new PrepareItemCraftEvent(bench.player, matrix, CRATE, CraftItemEvent.RecipeKind.SHAPELESS, false,
        FakeItem.of("chest")));
    CraftItemEvent click = bench.adapt.post(new CraftItemEvent(bench.player, InventoryKind.WORKBENCH, 0, 0, ClickKind.LEFT,
        InventoryAction.PICKUP_ALL, -1, FakeItem.of("chest"), FakeItem.empty(), CRATE, CraftItemEvent.RecipeKind.SHAPELESS,
        matrix));
    assertThat(click.isCancelled()).isFalse();
    bench.adapt.post(new ItemCraftedEvent(bench.player, click.currentItem().copy(), click.recipeKey()));
    bench.advance(1);
    return click.currentItem().copyWithAmount(1);
  }

  private MasonsTemplate.Data data() {
    return new MasonsTemplate.Data();
  }

  private ItemRef template() {
    MasonsTemplate tool = MasonsTemplate.find();
    MasonsTemplate.Data pattern = data();
    bench.world.set(10, Y, 10, "stone");
    pattern.pattern = ArchitectPattern.copy(bench.world, 10, Y, 10, 10, Y, 10);
    return tool.create(pattern);
  }

  /** A stone block {@code distance} blocks ahead on the look ray from the eyes. */
  private int farBlock(int distance) {
    bench.world.set(0, Y + 1, distance, "stone");
    return distance;
  }

  private void clickBlock(int distance) {
    ItemRef wand = ChalkWandItem.create(Mode.LINE);
    bench.player.holding(wand);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_BLOCK, Hand.MAIN_HAND, wand,
        bench.world.blockAt(0, Y + 1, distance), art.arcane.adapt.platform.value.BlockFace.UP, null, UseResult.DEFAULT,
        UseResult.DEFAULT));
  }

  private void clickAir(InteractAction action) {
    bench.adapt.post(new PlayerInteractEvent(bench.player, action, Hand.MAIN_HAND, bench.player.inventory().mainHand(),
        null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  private List<BlockRef> cells(int from, int to, int y, int z) {
    List<BlockRef> cells = new ArrayList<>();
    for (int x = from; x <= to; x++) {
      cells.add(bench.world.blockAt(x, y, z));
    }
    return cells;
  }

  private record DenyEastOf(double x) implements Protector {
    @Override
    public String name() {
      return "claims";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, @Nullable Loc location, @Nullable EntityRef victim, Id adaptation) {
      return location == null || location.x() <= x;
    }
  }
}
