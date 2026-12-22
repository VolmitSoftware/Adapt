package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.AdaptApi;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.engine.data.WorldDataPort;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.content.item.multiItems.OmniTool;
import art.arcane.adapt.content.adaptation.rift.RiftInflatedPocketDimension;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.event.inventory.InventoryAction;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.SlotKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.menu.ClickKind;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
import art.arcane.adapt.testkit.FakePlacements;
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
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

class ExcavationRuntimeTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    platform.items().durability("iron_shovel", 250);
    world = platform.world();
    player = platform.player("Digger", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_shovel", 250));
    adapt = TestAdapt.start(platform, List.of(SkillExcavation.class, SkillRift.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private void learn(Class<? extends Adaptation<?>> type, int level) {
    learn("excavation", type, level);
  }

  private void learn(String skillName, Class<? extends Adaptation<?>> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill(skillName);
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine(skillName).setAdaptation(adaptation, level);
        return;
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private <T extends Adaptation<?>> T adaptation(Class<T> type) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("excavation");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private double stat(String key) {
    return profile.getData().getStat(key);
  }

  @Test
  void skillRegistersEveryAdaptation() {
    assertThat(AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("excavation").getAdaptations()).hasSize(13);
  }

  @Test
  void skillCountsShovelBreaksAndLooseGround() {
    BlockRef gravel = world.set(0, 60, 0, "gravel").blockAt(0, 60, 0);

    adapt.post(new BlockBreakEvent(player, gravel, true, 0));

    assertThat(stat("excavation.blocks.broken")).isEqualTo(1D);
    assertThat(stat("excavation.gravel")).isEqualTo(1D);
  }

  @Test
  void skillIgnoresBreaksWithoutAShovel() {
    player.holding(FakeItem.of("stick"));

    adapt.post(new BlockBreakEvent(player, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0), true, 0));

    assertThat(stat("excavation.blocks.broken")).isZero();
  }

  @Test
  void dropToInventoryCatchesShovelDrops() {
    learn(ExcavationDropToInventory.class, 1);
    BlockRef dirt = world.blockAt(0, 60, 0);
    List<ItemEntityRef> entities = new ArrayList<>();
    entities.add(world.createItemEntity(dirt.center().position(), FakeItem.of("dirt")));

    BlockDropItemEvent event = adapt.post(new BlockDropItemEvent(player, dirt, FakeBlockState.of("dirt"), entities));

    assertThat(event.items()).isEmpty();
    assertThat(stat("excavation.drop-to-inv.items-caught")).isEqualTo(1D);
    boolean caught = false;
    for (ItemRef item : player.inventory().contents()) {
      caught |= item.type().equals(Id.minecraft("dirt"));
    }
    assertThat(caught).isTrue();
  }

  private double dropToInventoryXp(boolean placed) {
    learn(ExcavationDropToInventory.class, 1);
    AdaptPorts.install(WorldDataPort.class, new FakePlacements());
    BlockRef dirt = world.set(0, 60, 0, "dirt").blockAt(0, 60, 0);
    if (placed) {
      XpProvenance.recordPlacement(dirt, null);
    }
    List<ItemEntityRef> entities = new ArrayList<>();
    entities.add(world.createItemEntity(dirt.center().position(), FakeItem.of("dirt")));
    double before = profile.getData().getSkillLine("excavation").getXp();

    adapt.post(new BlockDropItemEvent(player, dirt, FakeBlockState.of("dirt"), entities));
    profile.getData().getSkillLine("excavation").flushXpPool(null);

    assertThat(stat("excavation.drop-to-inv.items-caught")).isEqualTo(1D);
    return profile.getData().getSkillLine("excavation").getXp() - before;
  }

  @Test
  void dropToInventoryPaysNoXpForAPlacedBlock() {
    assertThat(dropToInventoryXp(true)).isZero();
  }

  @Test
  void dropToInventoryPaysXpForNaturalGround() {
    assertThat(dropToInventoryXp(false)).isPositive();
  }

  @Test
  void softFallReducesFallDamageOnSoftGround() {
    learn(ExcavationSoftFall.class, 1);
    world.set(0, 60, 0, "sand");

    EntityDamageEvent event = adapt.post(new EntityDamageEvent(player, DamageCause.FALL, Id.minecraft("fall"), 10D,
        FinalDamage.IDENTITY));

    assertThat(event.damage()).isLessThan(10D);
    assertThat(stat("excavation.soft-fall.damage-prevented")).isPositive();
  }

  private static ItemRef omniTool(String... parts) {
    ItemRef[] items = new ItemRef[parts.length];
    for (int i = 0; i < parts.length; i++) {
      items[i] = FakeItem.tool(parts[i], 250);
    }
    return new OmniTool().build(items);
  }

  private PlayerDropItemEvent sneakDrop(ItemEntityRef entity) {
    player.setSneaking(true);
    return new PlayerDropItemEvent(player, entity);
  }

  @Test
  void omniToolDoesNotSplitADropThePocketDimensionRefused() {
    learn(ExcavationOmniTool.class, 3);
    learn("rift", RiftInflatedPocketDimension.class, 1);
    for (int slot = 0; slot < player.enderChest().size(); slot++) {
      player.enderChest().setItem(slot, FakeItem.of("stone"));
    }
    PlayerDropItemEvent drop = sneakDrop(world.dropItem(player.location().position(),
        omniTool("iron_pickaxe", "iron_shovel")));

    adapt.post(drop);

    assertThat(drop.isCancelled()).isTrue();
    assertThat(world.items()).hasSize(1);
  }

  @Test
  void omniToolDoesNotSplitADropThePocketDimensionStored() {
    learn(ExcavationOmniTool.class, 3);
    learn("rift", RiftInflatedPocketDimension.class, 1);
    PlayerDropItemEvent drop = sneakDrop(world.dropItem(player.location().position(),
        omniTool("iron_pickaxe", "iron_shovel")));

    adapt.post(drop);

    assertThat(world.items()).isEmpty();
  }

  @Test
  void omniToolDoesNotSplitADropAnotherHandlerTook() {
    learn(ExcavationOmniTool.class, 3);
    ItemEntityRef entity = world.dropItem(player.location().position(), omniTool("iron_pickaxe", "iron_shovel"));
    PlayerDropItemEvent drop = sneakDrop(entity);
    entity.remove();

    adapt.post(drop);

    assertThat(world.items()).isEmpty();
  }

  @Test
  void omniToolSplitsAPlainSneakDrop() {
    learn(ExcavationOmniTool.class, 3);
    PlayerDropItemEvent drop = sneakDrop(world.createItemEntity(player.location().position(),
        omniTool("iron_pickaxe", "iron_shovel")));

    adapt.post(drop);

    assertThat(world.items()).hasSize(2);
  }

  @Test
  void omniToolSplitsASneakDropNotYetInTheWorld() {
    learn(ExcavationOmniTool.class, 3);
    FakeItemEntity entity = (FakeItemEntity) world.createItemEntity(player.location().position(),
        omniTool("iron_pickaxe", "iron_shovel"));
    entity.setValid(false);

    adapt.post(sneakDrop(entity));

    assertThat(world.items()).hasSize(2);
  }

  @Test
  void omniToolSplitsForAHolderWithoutTheAdaptationSoItIsNeverStuck() {
    PlayerDropItemEvent drop = sneakDrop(world.createItemEntity(player.location().position(),
        omniTool("iron_pickaxe", "iron_shovel")));

    adapt.post(drop);

    assertThat(world.items()).hasSize(2);
  }

  private InventoryClickEvent shiftClick(InventoryKind clicked, SlotKind slotKind, ItemRef current, ItemRef cursor) {
    return new InventoryClickEvent(player, InventoryKind.CHEST, clicked, 0, 0, slotKind, ClickKind.SHIFT_LEFT,
        InventoryAction.MOVE_TO_OTHER_INVENTORY, -1, current, cursor);
  }

  @Test
  void aFullOmniToolCanBeShiftClicked() {
    learn(ExcavationOmniTool.class, 1);
    InventoryClickEvent click = adapt.post(shiftClick(InventoryKind.PLAYER, SlotKind.CONTAINER,
        omniTool("iron_pickaxe", "iron_shovel"), FakeItem.empty()));

    assertThat(click.isCancelled()).isFalse();
  }

  @Test
  void omniToolDoesNotMergeIntoACancelledClick() {
    learn(ExcavationOmniTool.class, 3);
    ItemRef cursor = FakeItem.tool("iron_pickaxe", 250);
    ItemRef icon = FakeItem.tool("iron_shovel", 250);
    InventoryClickEvent click = shiftClick(InventoryKind.CHEST, SlotKind.CONTAINER, icon, cursor);
    click.setCancelled(true);

    adapt.post(click);

    assertThat(click.cursor()).isSameAs(cursor);
    assertThat(click.currentItem()).isSameAs(icon);
  }

  @Test
  void omniToolDoesNotMergeIntoAStationSlot() {
    learn(ExcavationOmniTool.class, 3);
    ItemRef cursor = FakeItem.tool("iron_pickaxe", 250);
    ItemRef result = FakeItem.tool("iron_shovel", 250);

    InventoryClickEvent click = adapt.post(shiftClick(InventoryKind.SMITHING, SlotKind.RESULT, result, cursor));

    assertThat(click.cursor()).isSameAs(cursor);
    assertThat(click.currentItem()).isSameAs(result);
  }

  @Test
  void omniToolMergesTwoToolsInThePlayerInventory() {
    learn(ExcavationOmniTool.class, 3);
    InventoryClickEvent click = adapt.post(shiftClick(InventoryKind.PLAYER, SlotKind.CONTAINER,
        FakeItem.tool("iron_shovel", 250), FakeItem.tool("iron_pickaxe", 250)));

    assertThat(click.isCancelled()).isTrue();
    assertThat(new OmniTool().isMultiItem(click.currentItem())).isTrue();
  }

  @Test
  void aBreakRefusedForAHolderWithoutTheAdaptationSaysWhatItNeeds() {
    player.holding(omniTool("iron_pickaxe", "iron_shovel"));

    BlockBreakEvent dig = adapt.post(new BlockBreakEvent(player, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0), true, 0));

    assertThat(dig.isCancelled()).isTrue();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("OMNI - T.O.O.L."));
  }

  @Test
  void aMergeOverCapacitySaysHowManyToolsFit() {
    learn(ExcavationOmniTool.class, 1);
    int slots = adaptation(ExcavationOmniTool.class).getSlots(1);
    String[] parts = new String[slots];
    for (int index = 0; index < slots; index++) {
      parts[index] = index % 2 == 0 ? "iron_pickaxe" : "iron_shovel";
    }

    adapt.post(shiftClick(InventoryKind.PLAYER, SlotKind.CONTAINER, omniTool(parts), FakeItem.tool("iron_axe", 250)));

    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("At most " + slots + " tools"));
  }

  private double digWithFinds(String block, boolean placed, String statKey) {
    ExcavationMudlark mudlark = adaptation(ExcavationMudlark.class);
    mudlark.getConfig().bonusChanceBase = 1D;
    mudlark.getConfig().maxBonusChance = 1D;
    ExcavationTreasureHunter treasure = adaptation(ExcavationTreasureHunter.class);
    treasure.getConfig().treasureChanceBase = 1D;
    treasure.getConfig().maxTreasureChance = 1D;
    ExcavationGraveDigger grave = adaptation(ExcavationGraveDigger.class);
    grave.getConfig().lootChanceBase = 1D;
    grave.getConfig().maxLootChance = 1D;
    grave.getConfig().maxGraveChance = 0D;
    learn(ExcavationMudlark.class, 5);
    learn(ExcavationTreasureHunter.class, 5);
    learn(ExcavationGraveDigger.class, 5);
    BlockRef dug = world.set(0, 60, 0, block).blockAt(0, 60, 0);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(placed);
      adapt.post(new BlockBreakEvent(player, dug, true, 0));
    }

    return stat(statKey);
  }

  @Test
  void mudlarkGivesNoBonusForAPlacedBlock() {
    assertThat(digWithFinds("soul_sand", true, "excavation.mudlark.bonus-drops")).isZero();
  }

  @Test
  void mudlarkGivesABonusForNaturalGround() {
    assertThat(digWithFinds("soul_sand", false, "excavation.mudlark.bonus-drops")).isEqualTo(1D);
  }

  @Test
  void treasureHunterFindsNothingInAPlacedBlock() {
    assertThat(digWithFinds("sand", true, "excavation.treasure-hunter.treasures-found")).isZero();
  }

  @Test
  void graveDiggerFindsNothingInAPlacedBlock() {
    assertThat(digWithFinds("dirt", true, "excavation.grave-digger.bones-unearthed")).isZero();
  }

  @Test
  void graveDiggerFindsBonesInNaturalGround() {
    assertThat(digWithFinds("dirt", false, "excavation.grave-digger.bones-unearthed")).isEqualTo(1D);
  }

  private void sneakRightClick(InteractAction action, BlockRef block) {
    player.setSneaking(true);
    player.setFoodLevel(20);
    adapt.post(new PlayerInteractEvent(player, action, Hand.MAIN_HAND, player.inventory().mainHand(), block,
        block == null ? null : BlockFace.UP, null, block == null ? UseResult.DENY : UseResult.DEFAULT, UseResult.DEFAULT));
  }

  @Test
  void sneakRightClickOnGroundBurrowsWithoutAnEarthWave() {
    learn(ExcavationEarthMover.class, 1);
    learn(ExcavationBurrow.class, 1);
    world.set(0, 59, 0, "dirt");
    world.set(0, 58, 0, "dirt");
    world.set(0, 57, 0, "stone");

    sneakRightClick(InteractAction.RIGHT_CLICK_BLOCK, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0));

    assertThat(stat("excavation.burrow.burrows-dug")).isEqualTo(1D);
    assertThat(stat("excavation.earth-mover.waves-unleashed")).isZero();
  }

  @Test
  void anEarthMoverWaveRefusedForHungerSaysSo() {
    learn(ExcavationEarthMover.class, 1);
    player.setSneaking(true);
    player.setFoodLevel(0);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(stat("excavation.earth-mover.waves-unleashed")).isZero();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void aBurrowRefusedForHungerSaysSo() {
    learn(ExcavationBurrow.class, 1);
    world.set(0, 59, 0, "dirt");
    world.set(0, 58, 0, "dirt");
    world.set(0, 57, 0, "stone");
    BlockRef ground = world.set(0, 60, 0, "dirt").blockAt(0, 60, 0);
    player.setSneaking(true);
    player.setFoodLevel(0);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), ground, BlockFace.UP, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(stat("excavation.burrow.burrows-dug")).isZero();
    assertThat(player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Too hungry"));
  }

  @Test
  void sneakRightClickInTheAirWavesWithoutBurrowing() {
    learn(ExcavationEarthMover.class, 1);
    learn(ExcavationBurrow.class, 1);
    world.set(0, 60, 0, "dirt");
    world.set(0, 59, 0, "dirt");
    world.set(0, 58, 0, "dirt");
    world.set(0, 57, 0, "stone");

    sneakRightClick(InteractAction.RIGHT_CLICK_AIR, null);

    assertThat(stat("excavation.earth-mover.waves-unleashed")).isEqualTo(1D);
    assertThat(stat("excavation.burrow.burrows-dug")).isZero();
  }

  private SkillExcavation excavation() {
    return (SkillExcavation) adaptation(ExcavationBurrow.class).getSkill();
  }

  private void masterworkExcavation() {
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillExcavation.ID).setLevel(100);
    owner.masterwork(SkillExcavation.ID);
  }

  private void dig(int blocks) {
    for (int dug = 0; dug < blocks; dug++) {
      adapt.post(new BlockBreakEvent(player, world.set(3, 60, 3, "gravel").blockAt(3, 60, 3), true, 0));
    }
  }

  @Test
  void aMasterworkedDigLoadsOneEarthUpToTheCap() {
    masterworkExcavation();

    dig(5);
    assertThat(excavation().earth(player)).isEqualTo(5);

    dig(80);
    assertThat(excavation().earth(player)).isEqualTo(64);
  }

  @Test
  void aDigLoadsNoEarthWithoutMasterwork() {
    dig(20);

    assertThat(excavation().earth(player)).isZero();
    assertThat(excavation().spendEarth(player)).isFalse();
  }

  @Test
  void aDigWithoutAShovelOrForAProtectionProbeLoadsNoEarth() {
    masterworkExcavation();
    player.holding(FakeItem.of("stick"));
    dig(5);
    assertThat(excavation().earth(player)).isZero();

    player.holding(FakeItem.tool("iron_shovel", 250));
    BlockBreakEvent probe = new BlockBreakEvent(player, world.set(3, 60, 3, "gravel").blockAt(3, 60, 3), true, 0);
    probe.markProtectionProbe();
    adapt.post(probe);

    assertThat(excavation().earth(player)).isZero();
  }

  @Test
  void anUnmasterworkDropsTheLoadedEarth() {
    masterworkExcavation();
    dig(20);

    AdaptApi.players().require(player).unmasterwork(SkillExcavation.ID);

    assertThat(excavation().earth(player)).isZero();
    assertThat(excavation().spendEarth(player)).isFalse();
  }

  @Test
  void anEarthMoverWaveOnCooldownSpendsSixteenEarthInstead() {
    learn(ExcavationEarthMover.class, 1);
    masterworkExcavation();
    dig(20);

    sneakRightClick(InteractAction.RIGHT_CLICK_AIR, null);
    assertThat(stat("excavation.earth-mover.waves-unleashed")).isEqualTo(1D);
    assertThat(excavation().earth(player)).isEqualTo(20);

    sneakRightClick(InteractAction.RIGHT_CLICK_AIR, null);
    assertThat(stat("excavation.earth-mover.waves-unleashed")).isEqualTo(2D);
    assertThat(excavation().earth(player)).isEqualTo(4);

    sneakRightClick(InteractAction.RIGHT_CLICK_AIR, null);
    assertThat(stat("excavation.earth-mover.waves-unleashed")).isEqualTo(2D);
    assertThat(excavation().earth(player)).isEqualTo(4);
  }

  @Test
  void aBurrowOnCooldownSpendsSixteenEarthInstead() {
    learn(ExcavationBurrow.class, 1);
    masterworkExcavation();
    dig(20);
    for (int y = 59; y >= 50; y--) {
      world.set(0, y, 0, "dirt");
    }
    sneakRightClick(InteractAction.RIGHT_CLICK_BLOCK, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0));
    assertThat(stat("excavation.burrow.burrows-dug")).isEqualTo(1D);
    assertThat(excavation().earth(player)).isEqualTo(20);

    sneakRightClick(InteractAction.RIGHT_CLICK_BLOCK, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0));
    assertThat(stat("excavation.burrow.burrows-dug")).isEqualTo(2D);
    assertThat(excavation().earth(player)).isEqualTo(4);

    sneakRightClick(InteractAction.RIGHT_CLICK_BLOCK, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0));
    assertThat(stat("excavation.burrow.burrows-dug")).isEqualTo(2D);
  }

  @Test
  void aMasterworkedBurrowTunesItsDescentAtTheRaisedLevel() {
    ExcavationBurrow burrow = adaptation(ExcavationBurrow.class);
    learn(ExcavationBurrow.class, burrow.getMaxLevel());
    PlayerProfile owner = AdaptApi.players().require(player);
    owner.skill(SkillExcavation.ID).setLevel(100);
    owner.masterwork(SkillExcavation.ID);
    assertThat(burrow.masterworked(player)).isTrue();
    world.set(0, 59, 0, "dirt");
    world.set(0, 58, 0, "dirt");
    world.set(0, 57, 0, "stone");
    Descents descents = new Descents();
    AdaptPorts.install(MotionPort.class, descents);
    try {
      sneakRightClick(InteractAction.RIGHT_CLICK_BLOCK, world.set(0, 60, 0, "dirt").blockAt(0, 60, 0));
    } finally {
      AdaptPorts.uninstall(MotionPort.class);
    }

    assertThat(descents.levels)
        .containsExactly(burrow.getMaxLevel() + AdaptConfig.get().getMasterwork().getBonusLevels());
  }

  /** A motion port that records the level each Burrow descent is tuned at. */
  private static final class Descents implements MotionPort {
    private final List<Integer> levels = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void grant(PlayerRef player, Id kernel, MotionTuning tuning) {
      if (ExcavationMotion.BURROW_DESCENT.equals(kernel)) {
        levels.add(tuning.level());
      }
    }
  }
}
