package art.arcane.adapt.content.skill;

import art.arcane.adapt.AdaptCore;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.engine.world.PlayerSkillLine;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerExpChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeContainer;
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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SkillDiscoveryRuntimeTest {
  @TempDir
  Path data;

  private FakeWorld world;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;

  @BeforeEach
  void start() {
    TestPlatform platform = TestPlatform.builder(data).build();
    world = platform.world();
    player = platform.player("Explorer", 0.5D, 61D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillDiscovery.class));
    profile = adapt.join(player);
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void clickingABlockRecordsItsStateAndItemOnce() {
    world.set(2, 60, 0, "stone");
    BlockRef block = world.blockAt(2, 60, 0);

    adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, FakeItem.empty(),
        block, null, null, UseResult.DEFAULT, UseResult.DEFAULT));

    assertThat(profile.getData().getSeenBlocks().isNewDiscovery(block.state().asString())).isFalse();
    assertThat(profile.getData().getSeenItems().isNewDiscovery("STONE")).isFalse();
    assertThat(profile.getData().getStat("discovery.blocks")).isEqualTo(1D);
    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(1D);
  }

  @Test
  void anotherStateOfTheSameBlockIsNotANewDiscovery() {
    SkillDiscovery skill = (SkillDiscovery) AdaptCore.get().getAdaptServer().getSkillRegistry().getSkill("discovery");
    Loc at = new Loc(world, 2D, 60D, 0D);

    skill.seeBlock(player, noteBlock(3), at);
    skill.seeBlock(player, noteBlock(4), at);

    assertThat(profile.getData().getStat("discovery.blocks")).isEqualTo(1D);
    assertThat(profile.getData().getSeenBlocks().getSeen()).containsExactly("minecraft:note_block");
  }

  private static BlockStateRef noteBlock(int note) {
    BlockStateRef state = mock(BlockStateRef.class);
    when(state.type()).thenReturn(Id.minecraft("note_block"));
    when(state.asString()).thenReturn("minecraft:note_block[instrument=harp,note=" + note + ",powered=false]");
    return state;
  }

  @Test
  void aKeylessEntityTypeIsRecordedAsUnknownAndAKeylessBiomeIsSkipped() {
    SkillDiscovery discovery = (SkillDiscovery) adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
    EntityRef keyless = mock(EntityRef.class);
    when(keyless.type()).thenReturn(null);

    discovery.seeEntity(player, keyless);

    assertThat(profile.getData().getSeenMobs().isNewDiscovery("UNKNOWN")).isFalse();
    assertThat(profile.getData().getStat("discovery.mobs")).isEqualTo(1D);
    assertThat(discovery.seeBiome(player, null)).isFalse();
    assertThat(profile.getData().getStat("discovery.biomes")).isZero();
  }

  @Test
  void vanillaXpPastTheBurstCapPaysNoDiscoveryXp() {
    player.setLevel(5);
    PlayerSkillLine line = profile.getData().getSkillLine("discovery");
    adapt.post(new PlayerExpChangeEvent(player, 250));
    adapt.platform().scheduler().advance(2);
    line.flushXpPool(null);
    double capped = line.getXp();
    assertThat(capped).isPositive();

    adapt.post(new PlayerExpChangeEvent(player, 400));
    adapt.platform().scheduler().advance(2);
    line.flushXpPool(null);

    assertThat(line.getXp()).isEqualTo(capped);
  }

  @Test
  void eatingRecordsTheFoodUnderItsBukkitName() {
    adapt.post(new PlayerItemConsumeEvent(player, FakeItem.of("apple"), Hand.MAIN_HAND, FakeItem.empty()));

    assertThat(profile.getData().getSeenFoods().isNewDiscovery("APPLE")).isFalse();
    assertThat(profile.getData().getStat("discovery.foods")).isEqualTo(1D);
  }

  @Test
  void openingAContainerPaysEachNewItemTypeOnce() {
    FakeContainer chest = chestWith("stone", "stone", "dirt", "apple");

    open(chest);

    assertThat(profile.getData().getSeenItems().isNewDiscovery("STONE")).isFalse();
    assertThat(profile.getData().getSeenItems().isNewDiscovery("DIRT")).isFalse();
    assertThat(profile.getData().getSeenItems().isNewDiscovery("APPLE")).isFalse();
    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(3D);
  }

  @Test
  void reopeningAContainerPaysNothing() {
    FakeContainer chest = chestWith("stone", "dirt");
    open(chest);
    adapt.post(new InventoryCloseEvent(player, InventoryKind.CHEST));

    open(chest);

    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(2D);
  }

  @Test
  void anItemEnteringTheInventoryPaysOnce() {
    player.inventory().setItem(4, FakeItem.of("emerald"));
    adapt.awaitTicks(() -> profile.getData().getStat("discovery.items") >= 1D, 5_000L);

    player.inventory().setItem(5, FakeItem.of("emerald"));
    long due = System.currentTimeMillis() + 1_500L;
    adapt.awaitTicks(() -> System.currentTimeMillis() >= due, 5_000L);

    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(1D);
    assertThat(profile.getData().getSeenItems().isNewDiscovery("EMERALD")).isFalse();
  }

  @Test
  void aHugeContainerIsReadOverSeveralTicksAndPaysEachTypeOnce() {
    int slots = 200_000;
    int types = 40;
    int spacing = slots / types;
    FakeContainer vault = new FakeContainer(slots);
    FakeItem filler = FakeItem.of("cobblestone");
    for (int slot = 0; slot < slots; slot++) {
      vault.setItem(slot, slot % spacing == spacing - 1 ? FakeItem.of("vault_item_" + (slot / spacing)) : filler);
    }

    open(vault);
    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(1D);
    adapt.awaitTicks(() -> profile.getData().getStat("discovery.items") >= types + 1, 30_000L);
    open(vault);
    long due = System.currentTimeMillis() + 500L;
    adapt.awaitTicks(() -> System.currentTimeMillis() >= due, 5_000L);

    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(types + 1D);
  }

  @Test
  void aVirtualInventoryPaysOnlyWhenVirtualContainersAreOn() {
    SkillDiscovery discovery = (SkillDiscovery) adapt.core().getAdaptServer().getSkillRegistry().getSkill("discovery");
    FakeContainer menu = chestWith("diamond");

    adapt.post(new InventoryOpenEvent(player, InventoryKind.CHEST, menu, null, null));
    assertThat(profile.getData().getStat("discovery.items")).isZero();

    discovery.getConfig().discoverVirtualContainers = true;
    adapt.post(new InventoryOpenEvent(player, InventoryKind.CHEST, menu, null, null));
    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(1D);
  }

  @Test
  void theEnderChestCountsAsARealContainer() {
    player.enderChest().setItem(0, FakeItem.of("ender_pearl"));

    adapt.post(new InventoryOpenEvent(player, InventoryKind.ENDER_CHEST, player.enderChest(), null, null));

    assertThat(profile.getData().getStat("discovery.items")).isEqualTo(1D);
  }

  private FakeContainer chestWith(String... items) {
    FakeContainer chest = new FakeContainer(27);
    for (int slot = 0; slot < items.length; slot++) {
      chest.setItem(slot, FakeItem.of(items[slot]));
    }
    return chest;
  }

  private void open(FakeContainer container) {
    world.set(2, 60, 0, "chest");
    adapt.post(new InventoryOpenEvent(player, InventoryKind.CHEST, container, world.blockAt(2, 60, 0), null));
  }
}
