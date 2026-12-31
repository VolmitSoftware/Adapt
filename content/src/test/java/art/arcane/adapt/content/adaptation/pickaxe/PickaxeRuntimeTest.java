package art.arcane.adapt.content.adaptation.pickaxe;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.event.AdaptEffectEvent;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.unarmed.PlacedBlocks;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.content.skill.SkillPickaxes;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.engine.masterwork.SkillMasterworks;
import art.arcane.adapt.engine.skill.SkillRegistry;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.xp.XpProvenance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.CueClients;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeInventory;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeItemEntity;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PickaxeRuntimeTest {
  @TempDir
  Path data;

  private TestPlatform platform;
  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Miner", 0.5D, 61D, 0.5D);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    adapt = TestAdapt.start(platform, List.of(SkillPickaxes.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    AdaptPorts.uninstall(MarkPort.class);
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  private <A extends Adaptation<?>> A learn(Class<A> type, int level) {
    Skill<?> skill = AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("pickaxe");
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (type.isInstance(adaptation)) {
        profile.getData().getSkillLine("pickaxe").setAdaptation(adaptation, level);
        return type.cast(adaptation);
      }
    }
    throw new AssertionError("No adaptation " + type.getSimpleName());
  }

  private List<AdaptEffectEvent> sent(Id cue) {
    List<AdaptEffectEvent> sent = new ArrayList<>();
    adapt.bus().register(new Object(), AdaptEffectEvent.class, (AdaptEffectEvent event) -> {
      if (cue.equals(event.cue())) {
        sent.add(event);
      }
    });
    return sent;
  }

  private double stat(String key) {
    return profile.getData().getStat(key);
  }

  private BlockBreakEvent breakBlock(BlockRef block) {
    return adapt.post(new BlockBreakEvent(player, block, true, 0));
  }

  private BlockDropItemEvent drops(BlockRef block, String brokenType, Id spawnerType, ItemRef... items) {
    List<ItemEntityRef> entities = new ArrayList<>();
    for (ItemRef item : items) {
      entities.add(world.createItemEntity(block.center().position(), item));
    }
    return new BlockDropItemEvent(player, block, FakeBlockState.of(brokenType), entities, spawnerType);
  }

  @Test
  void oreChiselLimitsOneChipPerNaturalBlockIncludingAcrossToolsAndPlayers() {
    PickaxeChisel chisel = learn(PickaxeChisel.class, 1);
    chisel.getConfig().dropChanceBase = 1D;
    chisel.getConfig().breakChance = 0D;
    player.setSneaking(true);
    BlockRef ore = world.set(0, 61, 1, "diamond_ore").blockAt(0, 61, 1);
    BlockRef placed = world.set(0, 61, 2, "diamond_ore").blockAt(0, 61, 2);
    PlacedBlocks store = PlacedBlocks.install();
    try {
      XpProvenance.recordPlacement(placed, null);
      for (BlockRef block : List.of(placed, ore, ore)) {
        player.holding(FakeItem.tool("iron_pickaxe", 250));
        player.setCooldown(Id.minecraft("iron_pickaxe"), 0);
        adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
            player.inventory().mainHand(), block, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
      }
      assertThat(world.items()).hasSize(1);
      assertThat(world.items().getFirst().item().type()).isEqualTo(Id.minecraft("diamond"));
      assertThat(PickaxeChisel.admits(platform.player("Other", 1D, 61D, 1D), ore, FakeItem.empty())).isFalse();
    } finally {
      store.uninstall();
    }
  }

  @Test
  void whereTheSealCueIsNotAttachedAClientWithTheModSeesTheGemFrame() {
    PickaxeChisel chisel = learn(PickaxeChisel.class, 1);
    chisel.getConfig().dropChanceBase = 1D;
    chisel.getConfig().breakChance = 0D;
    player.setSneaking(true);
    BlockRef ore = world.set(0, 61, 1, "diamond_ore").blockAt(0, 61, 1);
    CueClients clients = CueClients.install(adapt, player);
    clients.plain(2.5D, 61D, 2.5D);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), ore, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(clients.cues(player)).containsOnlyOnce(TradeLooks.FRAME);
  }

  @Test
  void skillCountsBrokenOresAndTheirValue() {
    BlockRef ore = world.set(0, 60, 0, "iron_ore").blockAt(0, 60, 0);

    breakBlock(ore);

    assertThat(stat("pickaxe.blocks.broken")).isEqualTo(1D);
    assertThat(stat("pickaxe.ores")).isEqualTo(1D);
    assertThat(stat("pickaxe.blocks.value")).isPositive();
  }

  @Test
  void skillIgnoresBreaksWithoutAPickaxe() {
    player.holding(FakeItem.of("stick"));

    breakBlock(world.set(0, 60, 0, "iron_ore").blockAt(0, 60, 0));

    assertThat(stat("pickaxe.blocks.broken")).isZero();
  }

  @Test
  void stoneSkinBuildsResistanceTiersFromStoneBreaks() {
    learn(PickaxeStoneSkin.class, 2);
    BlockRef stone = world.set(0, 60, 0, "stone").blockAt(0, 60, 0);

    for (int i = 0; i < 4; i++) {
      breakBlock(stone);
    }
    assertThat(player.effect(Id.minecraft("resistance")).amplifier()).isZero();

    for (int i = 0; i < 4; i++) {
      breakBlock(stone);
    }
    assertThat(player.effect(Id.minecraft("resistance")).amplifier()).isEqualTo(1);
    assertThat(stat("pickaxe.stone-skin.stacks-gained")).isEqualTo(8D);
  }

  @Test
  void unbreakablePactKeepsTheLastDurabilityPoint() {
    learn(PickaxeUnbreakablePact.class, 1);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(249);
    player.holding(pickaxe);

    PlayerItemDamageEvent event = adapt.post(new PlayerItemDamageEvent(player, pickaxe, 1, 1));

    assertThat(event.isCancelled()).isTrue();
    assertThat(pickaxe.damage()).isEqualTo(249);
  }

  @Test
  void unbreakablePactSnapsOnThePlayersPick() {
    learn(PickaxeUnbreakablePact.class, 1);
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(249);
    player.holding(pickaxe);
    List<AdaptEffectEvent> snaps = sent(PickaxesDeclarations.CUE_PACT_SNAP);

    adapt.post(new PlayerItemDamageEvent(player, pickaxe, 1, 1));

    assertThat(snaps).singleElement().satisfies((AdaptEffectEvent snap) -> {
      assertThat(snap.entity()).isSameAs(player);
      assertThat(snap.args().flag("eternal")).isFalse();
      assertThat(snap.args().has("direction")).isTrue();
    });
  }

  @Test
  void obsidianRushSendsTheSurgeFlagAndNoColour() {
    learn(PickaxeObsidianRush.class, 3);
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    BlockRef obsidian = world.set(0, 60, 0, "obsidian").blockAt(0, 60, 0);
    List<AdaptEffectEvent> fractures = sent(PickaxesDeclarations.CUE_FRACTURE);

    adapt.post(new BlockDamageEvent(player, obsidian, player.inventory().mainHand(), false));
    breakBlock(obsidian);

    assertThat(fractures).hasSize(2);
    assertThat(fractures.get(0).args().flag("surge")).isTrue();
    assertThat(fractures.get(1).args().flag("surge")).isFalse();
    assertThat(fractures).allSatisfy((AdaptEffectEvent fracture) -> {
      assertThat(fracture.args().has("color")).isFalse();
      assertThat(fracture.args().id("block", null)).isEqualTo(Id.minecraft("obsidian"));
    });
  }

  @Test
  void autosmeltTurnsTheNativeRawDropIntoIngots() {
    learn(PickaxeAutosmelt.class, 1);
    BlockRef ore = world.blockAt(0, 60, 0);

    BlockDropItemEvent event = adapt.post(drops(ore, "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items()).hasSize(1);
    assertThat(event.items().getFirst().item().type()).isEqualTo(Id.minecraft("iron_ingot"));
    assertThat(stat("pickaxe.autosmelt.ores-smelted")).isEqualTo(1D);
  }

  @Test
  void autosmeltLeavesSilkTouchDropsAlone() {
    learn(PickaxeAutosmelt.class, 1);
    player.holding(FakeItem.tool("iron_pickaxe", 250).enchant("silk_touch", 1));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items().getFirst().item().type()).isEqualTo(Id.minecraft("raw_iron"));
  }

  @Test
  void dropToInventoryCatchesSmeltedDropsAfterAutosmelt() {
    learn(PickaxeAutosmelt.class, 1);
    learn(PickaxeDropToInventory.class, 1);

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items()).isEmpty();
    assertThat(player.inventory().item(1).type()).isEqualTo(Id.minecraft("iron_ingot"));
    assertThat(stat("pickaxe.drop-to-inv.items-caught")).isEqualTo(1D);
  }

  @Test
  void moddedInventoryPastTheVanillaSlotsKeepsCatchingDropsAndGivingXp() {
    learn(PickaxeDropToInventory.class, 1);
    FakeInventory modded = new FakeInventory(200_000);
    for (int slot = 0; slot < 36; slot++) {
      modded.setItem(slot, FakeItem.of("cobblestone").copyWithAmount(64));
    }
    player.setInventory(modded);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    double xpBefore = profile.getData().getSkillLine("pickaxe").getXp();
    BlockRef ore = world.set(0, 60, 0, "iron_ore").blockAt(0, 60, 0);

    breakBlock(ore);
    BlockDropItemEvent event = adapt.post(drops(ore, "iron_ore", null, FakeItem.of("raw_iron")));
    profile.getData().getSkillLine("pickaxe").flushXpPool(null);

    assertThat(event.items()).isEmpty();
    assertThat(modded.item(modded.storageSlot(36)).type()).isEqualTo(Id.minecraft("raw_iron"));
    assertThat(stat("pickaxe.drop-to-inv.items-caught")).isEqualTo(1D);
    assertThat(profile.getData().getSkillLine("pickaxe").getXp()).isGreaterThan(xpBefore);
  }

  @Test
  void silkSpawnerDropsTheSpawnerWithItsMobAndCommitsAtMonitor() {
    learn(PickaxeSilkSpawner.class, 2);
    player.setSneaking(true);
    BlockRef spawner = world.blockAt(0, 60, 0);

    BlockDropItemEvent event = adapt.post(drops(spawner, "spawner", Id.minecraft("zombie")));

    assertThat(event.items()).hasSize(1);
    FakeItemEntity drop = (FakeItemEntity) event.items().getFirst();
    assertThat(((FakeItem) drop.item()).spawnedType()).isEqualTo(Id.minecraft("zombie"));
    assertThat(drop.owner()).isEqualTo(player.uuid());
    assertThat(stat("pickaxe.silk-spawner.spawners-collected")).isEqualTo(1D);
  }

  @Test
  void silkSpawnerCommitsNothingWhenTheDropIsCancelledAfterPreparing() {
    learn(PickaxeSilkSpawner.class, 2);
    player.setSneaking(true);
    BlockDropItemEvent event = drops(world.blockAt(0, 60, 0), "spawner", Id.minecraft("zombie"));

    adapt.bus().post(event, EventPriority.HIGH);
    event.setCancelled(true);
    adapt.bus().post(event, EventPriority.MONITOR);

    assertThat(event.items()).hasSize(1);
    assertThat(stat("pickaxe.silk-spawner.spawners-collected")).isZero();
  }

  @Test
  void aSpawnerDropAClaimPluginCancelsTakesTheLiftedSpawnerBack() {
    learn(PickaxeSilkSpawner.class, 2);
    player.setSneaking(true);
    adapt.bus().register(this, BlockDropItemEvent.class, EventPriority.HIGHEST,
        (BlockDropItemEvent claimed) -> claimed.setCancelled(true));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "spawner", Id.minecraft("zombie")));

    assertThat(event.isCancelled()).isTrue();
    assertThat(event.items()).hasSize(1);
    assertThat(event.items().getFirst().isValid()).isFalse();
    assertThat(stat("pickaxe.silk-spawner.spawners-collected")).isZero();
  }

  @Test
  void veinminerBreaksTheConnectedVeinAcrossDeepslateOnTheNextTick() {
    learn(PickaxeVeinminer.class, 1);
    player.setSneaking(true);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore").set(1, 61, 0, "iron_ore")
        .set(2, 61, 0, "deepslate_iron_ore").set(0, 60, 2, "gold_ore");
    BlockRef origin = world.blockAt(0, 60, 0);

    breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(platform.protection().broken()).hasSize(3);
    assertThat(world.blockAt(2, 61, 0).isAir()).isTrue();
    assertThat(world.blockAt(0, 60, 2).type()).isEqualTo(Id.minecraft("gold_ore"));
    assertThat(stat("pickaxe.veinminer.ores-veinmined")).isEqualTo(4D);
  }

  @Test
  void veinminerWaitsWhenTheOriginWasNotBroken() {
    learn(PickaxeVeinminer.class, 1);
    player.setSneaking(true);
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore");

    breakBlock(world.blockAt(0, 60, 0));
    platform.scheduler().advance(1);

    assertThat(platform.protection().broken()).isEmpty();
  }

  @Test
  void tunnelBoreBreaksTheBlockAboveAtLevelOne() {
    learn(PickaxeTunnelBore.class, 1);
    player.setSneaking(true);
    world.set(0, 60, 1, "stone").set(0, 61, 1, "stone").set(1, 60, 1, "stone");
    BlockRef origin = world.blockAt(0, 60, 1);

    breakBlock(origin);
    origin.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(0, 61, 1).isAir()).isTrue();
    assertThat(world.blockAt(1, 60, 1).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(stat("pickaxe.tunnel-bore.blocks-bored")).isEqualTo(1D);
  }

  @Test
  void tunnelBoreFacingMatchesVanillaYaw() {
    assertThat(PickaxeBore.facing(0F).dz()).isEqualTo(1);
    assertThat(PickaxeBore.facing(90F).dx()).isEqualTo(-1);
    assertThat(PickaxeBore.facing(180F).dz()).isEqualTo(-1);
    assertThat(PickaxeBore.facing(-90F).dx()).isEqualTo(1);
  }

  @Test
  void quarrySenseScansOverTicksAndRevealsOresPrivately() {
    learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    world.set(3, 60, 0, "diamond_ore").set(-2, 61, 1, "stone");

    PlayerInteractEvent event = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));

    assertThat(event.useItem()).isEqualTo(UseResult.DENY);
    adapt.awaitTicks(() -> !displays.shown.isEmpty(), 5_000L);
    assertThat(displays.shown).containsExactly("ore-3:60:0");
    assertThat(player.hasCooldown(Id.minecraft("iron_pickaxe"))).isTrue();
    assertThat(player.inventory().mainHand().damage()).isPositive();
    assertThat(stat("pickaxe.quarry-sense.scans")).isEqualTo(1D);
  }

  @Test
  void aBreakClearsOnlyViewersOfThatQuarryMarkerInThatWorld() {
    PickaxeQuarrySense quarry = learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    FakePlayer bystander = platform.player("Bystander", 1D, 61D, 0D);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    world.set(3, 60, 0, "diamond_ore");
    BlockRef target = world.blockAt(3, 60, 0);
    quarry.on(new BlockBreakEvent(bystander, target, true, 0));
    assertThat(displays.cleared).isEmpty();

    sense();
    adapt.awaitTicks(() -> !displays.shown.isEmpty(), 5_000L);
    FakeWorld other = new FakeWorld("different");
    quarry.on(new BlockBreakEvent(bystander, other.set(3, 60, 0, "diamond_ore").blockAt(3, 60, 0), true, 0));
    quarry.on(new BlockBreakEvent(bystander, world.set(4, 60, 0, "diamond_ore").blockAt(4, 60, 0), true, 0));
    assertThat(displays.cleared).isEmpty();

    quarry.on(new BlockBreakEvent(bystander, target, true, 0));
    quarry.on(new BlockBreakEvent(bystander, target, true, 0));
    assertThat(displays.cleared).containsExactly(player.uuid() + "/ore-3:60:0");
  }

  @Test
  void aBreakDuringTheSonarDelayCancelsTheRevealEvenIfTheOreIsReplaced() {
    PickaxeQuarrySense quarry = learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    MarkPort marks = mock(MarkPort.class);
    when(marks.renders(any())).thenReturn(true);
    AdaptPorts.install(MarkPort.class, marks);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    world.set(3, 60, 0, "diamond_ore");
    sense();
    adapt.awaitTicks(() -> stat("pickaxe.quarry-sense.scans") == 1D, 5_000L);
    quarry.on(new BlockBreakEvent(player, world.blockAt(3, 60, 0), true, 0));
    platform.scheduler().advance(25);
    verify(marks, never()).box(any(), any(), any(), any(), any(), any(), anyInt());
    assertThat(displays.shown).isEmpty();
    assertThat(displays.cleared).isEmpty();
  }

  @Test
  void aClientOutlineClearsOnceWithoutTouchingTheDisplayFallback() {
    PickaxeQuarrySense quarry = learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    MarkPort marks = mock(MarkPort.class);
    when(marks.renders(any())).thenReturn(true);
    when(marks.box(any(), any(), any(), any(), any(), any(), anyInt())).thenReturn(true);
    AdaptPorts.install(MarkPort.class, marks);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    world.set(3, 60, 0, "diamond_ore");
    sense();
    adapt.awaitTicks(() -> stat("pickaxe.quarry-sense.scans") == 1D, 5_000L);
    platform.scheduler().advance(25);
    quarry.on(new BlockBreakEvent(player, world.blockAt(3, 60, 0), true, 0));
    verify(marks).clearViewerKey(PickaxeQuarrySense.ID.toString(), "ore-3:60:0", player.uuid());
    assertThat(displays.cleared).isEmpty();
  }

  @Test
  void staleQuarryExpiryCannotForgetARenewedRevealOrAnotherViewer() {
    QuarryMarkers markers = new QuarryMarkers();
    QuarryMarkers.Marker old = markers.reserve(player.uuid(), world.uid(), 3, 60, 0);
    QuarryMarkers.Marker renewed = markers.reserve(player.uuid(), world.uid(), 3, 60, 0);
    QuarryMarkers.Marker other = markers.reserve(UUID.randomUUID(), world.uid(), 3, 60, 0);
    QuarryMarkers.Marker delayed = markers.reserve(UUID.randomUUID(), world.uid(), 3, 60, 0);
    markers.shown(old, QuarryMarkers.Renderer.DISPLAY);
    markers.shown(renewed, QuarryMarkers.Renderer.DISPLAY);
    markers.shown(other, QuarryMarkers.Renderer.DISPLAY);
    markers.discard(old);

    QuarryMarkers.Marker duplicate = markers.reserve(player.uuid(), world.uid(), 3, 60, 0);
    markers.shown(duplicate, QuarryMarkers.Renderer.DISPLAY);
    assertThat(markers.broken(world.blockAt(3, 60, 0))).containsExactlyInAnyOrder(
        renewed.clear(QuarryMarkers.Renderer.DISPLAY), other.clear(QuarryMarkers.Renderer.DISPLAY));
    assertThat(markers.current(delayed)).isFalse();
    assertThat(markers.shown(delayed, QuarryMarkers.Renderer.DISPLAY)).isFalse();
    QuarryMarkers.Marker quit = markers.reserve(player.uuid(), world.uid(), 3, 60, 0);
    markers.clear(player.uuid());
    assertThat(markers.current(quit)).isFalse();
    QuarryMarkers.Marker shutdown = markers.reserve(player.uuid(), world.uid(), 3, 60, 0);
    markers.close();
    assertThat(markers.current(shutdown)).isFalse();
    assertThat(markers.reserve(player.uuid(), world.uid(), 3, 60, 0)).isNull();
  }

  @Test
  void quarrySenseCooldownCoversEveryPickaxeAndOutlastsARelog() {
    learn(PickaxeQuarrySense.class, 1);
    player.setSneaking(true);
    RecordingDisplays displays = new RecordingDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    world.set(3, 60, 0, "diamond_ore");
    sense();
    adapt.awaitTicks(() -> !displays.shown.isEmpty(), 5_000L);

    player.holding(FakeItem.tool("diamond_pickaxe", 250));
    assertThat(sense().useItem()).as("another pickaxe type").isNotEqualTo(UseResult.DENY);

    adapt.post(new PlayerQuitEvent(player));
    platform.scheduler().advance(2);
    player.setCooldown(Id.minecraft("iron_pickaxe"), 0);
    player.holding(FakeItem.tool("iron_pickaxe", 250));
    profile = adapt.join(player);
    assertThat(sense().useItem()).as("after a relog").isNotEqualTo(UseResult.DENY);
    platform.scheduler().advance(5);
    assertThat(stat("pickaxe.quarry-sense.scans")).isEqualTo(1D);
  }

  private PlayerInteractEvent sense() {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  @Test
  void deepCoreSpeedsUpDeepslateMining() {
    learn(PickaxeDeepCore.class, 1);
    BlockRef deepslate = world.set(0, 60, 0, "deepslate").blockAt(0, 60, 0);
    double before = player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    adapt.post(new BlockDamageEvent(player, deepslate, player.inventory().mainHand(), false));
    adapt.awaitTicks(() -> player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);

    assertThat(player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isGreaterThan(before);
  }

  @Test
  void keptSilkSpawnerDropsNoVanillaXp() {
    learn(PickaxeSilkSpawner.class, 2);
    player.setSneaking(true);
    BlockRef spawner = world.set(0, 60, 0, "spawner").blockAt(0, 60, 0);

    BlockBreakEvent event = adapt.post(new BlockBreakEvent(player, spawner, true, 30));

    assertThat(event.experience()).isZero();
  }

  @Test
  void silkSpawnerLeavesXpOfASpawnerItDoesNotKeep() {
    learn(PickaxeSilkSpawner.class, 2);
    BlockRef spawner = world.set(0, 60, 0, "spawner").blockAt(0, 60, 0);

    BlockBreakEvent event = adapt.post(new BlockBreakEvent(player, spawner, true, 30));

    assertThat(event.experience()).isEqualTo(30);
  }

  @Test
  void stoneSkinIgnoresPlacedStone() {
    learn(PickaxeStoneSkin.class, 4);
    BlockRef stone = world.set(0, 60, 0, "cobblestone").blockAt(0, 60, 0);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      for (int i = 0; i < 8; i++) {
        breakBlock(stone);
      }
    }

    assertThat(player.effect(Id.minecraft("resistance"))).isNull();
    assertThat(stat("pickaxe.stone-skin.stacks-gained")).isZero();
  }

  @Test
  void stoneSkinIgnoresBonusBreaks() {
    learn(PickaxeStoneSkin.class, 4);
    for (int i = 0; i < 8; i++) {
      BonusBreaks.breakBlock(player, world.set(0, 60, i + 2, "stone").blockAt(0, 60, i + 2), 0);
    }

    assertThat(player.effect(Id.minecraft("resistance"))).isNull();
  }

  @Test
  void repairRhythmDoesNotRepairOnPlacedBlocks() {
    PickaxeRepairRhythm rhythm = learn(PickaxeRepairRhythm.class, 5);
    rhythm.getConfig().chanceBase = 1D;
    rhythm.getConfig().maxChance = 1D;
    FakeItem pickaxe = FakeItem.tool("iron_pickaxe", 250).withDamage(100);
    player.holding(pickaxe);
    BlockRef stone = world.set(0, 60, 0, "cobblestone").blockAt(0, 60, 0);

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class))).thenReturn(true);
      breakBlock(stone);
    }
    platform.scheduler().advance(2);

    assertThat(player.inventory().mainHand().damage()).isEqualTo(100);
  }

  @Test
  void repairRhythmRepairsOnNaturalBlocks() {
    PickaxeRepairRhythm rhythm = learn(PickaxeRepairRhythm.class, 5);
    rhythm.getConfig().chanceBase = 1D;
    rhythm.getConfig().maxChance = 1D;
    player.holding(FakeItem.tool("iron_pickaxe", 250).withDamage(100));

    breakBlock(world.set(0, 60, 0, "stone").blockAt(0, 60, 0));
    platform.scheduler().advance(2);

    assertThat(player.inventory().mainHand().damage()).isLessThan(100);
  }

  @Test
  void deepCoreSpeedEndsWhenAnotherBlockIsDug() {
    learn(PickaxeDeepCore.class, 1);
    BlockRef deepslate = world.set(0, 60, 0, "deepslate").blockAt(0, 60, 0);
    BlockRef debris = world.set(1, 60, 0, "ancient_debris").blockAt(1, 60, 0);
    double before = player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    adapt.post(new BlockDamageEvent(player, deepslate, player.inventory().mainHand(), false));
    adapt.awaitTicks(() -> player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);
    adapt.post(new BlockDamageEvent(player, debris, player.inventory().mainHand(), false));
    platform.scheduler().advance(2);

    assertThat(player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void obsidianRushSpeedEndsWhenAnotherBlockIsDug() {
    learn(PickaxeObsidianRush.class, 3);
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));
    BlockRef obsidian = world.set(0, 60, 0, "obsidian").blockAt(0, 60, 0);
    BlockRef stone = world.set(1, 60, 0, "stone").blockAt(1, 60, 0);
    double before = player.attributeValue(Attributes.BLOCK_BREAK_SPEED);

    adapt.post(new BlockDamageEvent(player, obsidian, player.inventory().mainHand(), false));
    adapt.awaitTicks(() -> player.attributeValue(Attributes.BLOCK_BREAK_SPEED) > before, 2_000L);
    adapt.post(new BlockDamageEvent(player, stone, player.inventory().mainHand(), false));
    platform.scheduler().advance(2);

    assertThat(player.attributeValue(Attributes.BLOCK_BREAK_SPEED)).isEqualTo(before);
  }

  @Test
  void unlearnedAdaptationsStayInert() {
    world.set(0, 60, 0, "iron_ore").set(1, 60, 0, "iron_ore");
    player.setSneaking(true);

    breakBlock(world.blockAt(0, 60, 0));
    world.blockAt(0, 60, 0).setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(platform.protection().broken()).isEmpty();
    assertThat(player.effects()).isEmpty();
  }

  private static final class RecordingDisplays implements ViewerDisplayPort {
    private final List<String> shown = new ArrayList<>();
    private final List<String> cleared = new ArrayList<>();

    @Override
    public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                             Rgb glowColor, int durationTicks) {
      shown.add(key);
      return true;
    }

    @Override
    public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                            Rgb glowColor, double thickness, int durationTicks) {
      shown.add(key);
      return true;
    }

    @Override
    public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                              BlockStateRef block, Rgb glowColor, int durationTicks) {
      shown.add(key);
      return true;
    }

    @Override
    public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                       BlockStateRef block, Rgb glowColor) {
      shown.add(key);
      return true;
    }

    @Override
    public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
      return shown.contains(key);
    }

    @Override
    public void clearViewer(String channel, UUID viewerId) {
    }

    @Override
    public void clearViewerKey(String channel, String key, UUID viewerId) {
      cleared.add(viewerId + "/" + key);
    }

    @Override
    public void clearChannel(String channel) {
    }
  }

  private void masterwork() {
    profile.getData().addMasterwork(SkillPickaxes.ID);
  }

  @Test
  void masterworkedAutosmeltLeavesAncientDebrisAlone() {
    learn(PickaxeAutosmelt.class, 4);
    masterwork();
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "ancient_debris", null,
        FakeItem.of("ancient_debris")));

    assertThat(event.items()).hasSize(1);
    assertThat(event.items().getFirst().item().type()).isEqualTo(Id.minecraft("ancient_debris"));
  }

  @Test
  void masterworkedAutosmeltMakesSmeltedDropsFireproof() {
    learn(PickaxeAutosmelt.class, 1);
    masterwork();

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items().getFirst().item().type()).isEqualTo(Id.minecraft("iron_ingot"));
    assertThat(event.items().getFirst().isInvulnerable()).isTrue();
  }

  @Test
  void autosmeltWithoutMasterworkLeavesSmeltedDropsBurnable() {
    learn(PickaxeAutosmelt.class, 1);

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items().getFirst().isInvulnerable()).isFalse();
  }

  @Test
  void autosmeltLeavesAncientDebrisAloneWithoutMasterwork() {
    learn(PickaxeAutosmelt.class, 4);
    player.holding(FakeItem.tool("diamond_pickaxe", 1561));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "ancient_debris", null,
        FakeItem.of("ancient_debris")));

    assertThat(event.items().getFirst().item().type()).isEqualTo(Id.minecraft("ancient_debris"));
  }

  @Test
  void masterworkedSilkSpawnerKeepsTheSpawnerWithoutSneaking() {
    learn(PickaxeSilkSpawner.class, 2);
    masterwork();
    player.setSneaking(false);

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "spawner", Id.minecraft("zombie")));

    assertThat(event.items()).hasSize(1);
    assertThat(stat("pickaxe.silk-spawner.spawners-collected")).isEqualTo(1D);
  }

  @Test
  void silkSpawnerStillNeedsSneakingWithoutMasterwork() {
    learn(PickaxeSilkSpawner.class, 2);
    player.setSneaking(false);

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "spawner", Id.minecraft("zombie")));

    assertThat(event.items()).isEmpty();
    assertThat(stat("pickaxe.silk-spawner.spawners-collected")).isZero();
  }

  @Test
  void masterworkedDropToInventorySendsOverflowToTheEnderChestOnce() {
    learn(PickaxeDropToInventory.class, 1);
    masterwork();
    FakeInventory nearlyFull = new FakeInventory();
    for (int slot = 0; slot < 36; slot++) {
      nearlyFull.setItem(slot, FakeItem.of("cobblestone").copyWithAmount(64));
    }
    nearlyFull.setItem(1, FakeItem.of("raw_iron").copyWithAmount(63));
    player.setInventory(nearlyFull);
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "iron_ore", null,
        FakeItem.of("raw_iron").copyWithAmount(2)));

    assertThat(event.items()).isEmpty();
    assertThat(nearlyFull.item(1).amount()).isEqualTo(64);
    assertThat(player.enderChest().contains(Id.minecraft("raw_iron"), 1)).isTrue();
    assertThat(player.enderChest().contains(Id.minecraft("raw_iron"), 2)).isFalse();
  }

  @Test
  void masterworkedDropToInventorySendsADropWithNoRoomAtAllToTheEnderChest() {
    learn(PickaxeDropToInventory.class, 1);
    masterwork();
    FakeInventory full = new FakeInventory();
    for (int slot = 0; slot < 36; slot++) {
      full.setItem(slot, FakeItem.of("stone").copyWithAmount(64));
    }
    player.setInventory(full);
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "dirt", null, FakeItem.of("dirt")));

    assertThat(event.items()).isEmpty();
    assertThat(player.enderChest().contains(Id.minecraft("dirt"), 1)).isTrue();
  }

  @Test
  void aDropWithNoRoomFallsAsUsualWithoutMasterwork() {
    learn(PickaxeDropToInventory.class, 1);
    FakeInventory full = new FakeInventory();
    for (int slot = 0; slot < 36; slot++) {
      full.setItem(slot, FakeItem.of("stone").copyWithAmount(64));
    }
    player.setInventory(full);
    player.holding(FakeItem.tool("iron_pickaxe", 250));

    BlockDropItemEvent event = adapt.post(drops(world.blockAt(0, 60, 0), "dirt", null, FakeItem.of("dirt")));

    assertThat(event.items()).hasSize(1);
    assertThat(player.enderChest().contains(Id.minecraft("dirt"), 1)).isFalse();
  }

  @Test
  void masterworkedDropsFromABlockMinedAtRangeComeToTheMiner() {
    masterwork();
    BlockRef far = world.set(0, 61, 7, "iron_ore").blockAt(0, 61, 7);

    BlockDropItemEvent event = adapt.post(drops(far, "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items()).isEmpty();
    assertThat(player.inventory().contains(Id.minecraft("raw_iron"), 1)).isTrue();
    assertThat(player.inventory().contains(Id.minecraft("raw_iron"), 2)).isFalse();
  }

  @Test
  void dropsFromABlockInVanillaReachStayWhereTheyFall() {
    masterwork();
    BlockRef near = world.set(0, 61, 2, "iron_ore").blockAt(0, 61, 2);

    BlockDropItemEvent event = adapt.post(drops(near, "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items()).hasSize(1);
  }

  @Test
  void rangedDropsStayWhereTheyFallWithoutMasterwork() {
    BlockRef far = world.set(0, 61, 7, "iron_ore").blockAt(0, 61, 7);

    BlockDropItemEvent event = adapt.post(drops(far, "iron_ore", null, FakeItem.of("raw_iron")));

    assertThat(event.items()).hasSize(1);
  }

  @Test
  void masterworkPerkReachesFartherOnlyWhileAPickaxeIsHeld() {
    masterwork();
    double base = player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE);
    int held = player.inventory().heldSlot();
    player.inventory().setItem(held + 1, FakeItem.of("stick"));

    adapt.post(new PlayerItemHeldEvent(player, held + 1, held));
    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base + 3D);

    adapt.post(new PlayerItemHeldEvent(player, held, held + 1));
    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base);
  }

  @Test
  void masterworkedVeinminerStartsFromAnOreMinedPastVanillaReach() {
    masterwork();
    learn(PickaxeVeinminer.class, 1);
    player.setSneaking(true);
    world.set(0, 61, 7, "iron_ore").set(1, 61, 7, "iron_ore").set(1, 62, 7, "iron_ore");
    BlockRef far = world.blockAt(0, 61, 7);

    breakBlock(far);
    far.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(1, 61, 7).isAir()).isTrue();
    assertThat(world.blockAt(1, 62, 7).isAir()).isTrue();
  }

  @Test
  void masterworkedTunnelBoreBoresAroundStoneMinedPastVanillaReach() {
    masterwork();
    learn(PickaxeTunnelBore.class, 1);
    player.setSneaking(true);
    world.set(0, 61, 7, "stone").set(0, 62, 7, "stone");
    BlockRef far = world.blockAt(0, 61, 7);

    breakBlock(far);
    far.setType(Id.minecraft("air"), false);
    platform.scheduler().advance(1);

    assertThat(world.blockAt(0, 62, 7).isAir()).isTrue();
  }

  @Test
  void anUnmasterworkTakesTheExtraReachAwayAtOnce() {
    masterwork();
    double base = player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE);
    int held = player.inventory().heldSlot();
    adapt.post(new PlayerItemHeldEvent(player, held, held));
    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base + 3D);

    assertThat(SkillMasterworks.unmasterwork(profile.getData(), SkillPickaxes.ID)).isEqualTo(SkillMasterworks.Removal.UNMASTERWORKED);

    assertThat(player.attributeValue(Attributes.BLOCK_INTERACTION_RANGE)).isEqualTo(base);
  }
}
