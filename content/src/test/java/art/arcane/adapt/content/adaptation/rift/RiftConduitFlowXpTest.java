package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.engine.world.AdaptPlayer;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.event.server.ResourcesReloadedEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.TestAdapt;
import art.arcane.adapt.testkit.TestPlatform;
import art.arcane.adapt.testkit.XpPaid;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Moving the same items back and forth through a conduit pays only the transfer allowance, not every trip. */
class RiftConduitFlowXpTest {
  private static final Id COBBLESTONE = Id.minecraft("cobblestone");

  @TempDir
  Path data;

  private static final Text SAME = Text.key("adapt.rift.conduit.msg_same");

  private TestPlatform platform;
  private FakePlayer player;
  private TestAdapt adapt;
  private AdaptPlayer profile;
  private RiftConduit conduit;

  @BeforeEach
  void start() {
    platform = TestPlatform.builder(data).build();
    player = platform.player("Plumber", 0.5D, 64D, 0.5D);
    adapt = TestAdapt.start(platform, List.of(SkillRift.class));
    profile = adapt.join(player);
    conduit = (RiftConduit) adapt.core().getAdaptServer().getSkillRegistry().getAdaptation(RiftConduit.ID);
    profile.getData().getSkillLine("rift").setAdaptation(conduit, 4);
    adapt.post(new ResourcesReloadedEvent(ResourcesReloadedEvent.Cause.UNKNOWN));
  }

  @AfterEach
  void stop() {
    adapt.close();
    assertThat(adapt.handlerFailures()).isEmpty();
  }

  @Test
  void shuttlingTheSameItemsPaysOneAllowancePerMaterial() throws Exception {
    platform.world().set(2, 64, 0, "chest").blockEntity(new BlockPos(2, 64, 0));
    platform.world().set(4, 64, 0, "chest").blockEntity(new BlockPos(4, 64, 0));
    BlockRef a = platform.world().blockAt(2, 64, 0);
    BlockRef b = platform.world().blockAt(4, 64, 0);
    link(a, b);
    for (int slot = 0; slot < 6; slot++) {
      a.container().setItem(slot, new FakeItem(COBBLESTONE, 64));
    }

    for (int trip = 0; trip < 10; trip++) {
      close(trip % 2 == 0 ? a : b);
    }

    assertThat(count(a) + count(b)).isEqualTo(6 * 64);
    assertThat(profile.getData().getStat("rift.conduit.items-flowed")).isGreaterThan(64D);
    double allowance = new FakeItem(COBBLESTONE, 1).maxStackSize() * conduit.getConfig().xpPerFlow;
    // The first flow also pays the one-off usage baseline, about 1.3 XP.
    assertThat(XpPaid.by(profile, conduit)).isLessThan(allowance + 2D);
  }

  @Test
  void aTaglockClickOnACraftingTableWithoutSneakingOpensTheTable() {
    PlayerInteractEvent click = taglockClickOnCraftingTable();

    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
    assertThat(player.inventory().mainHand().amount()).isEqualTo(1);
  }

  @Test
  void anInertTaglockClickOnACraftingTableStillOpensTheTable() {
    profile.getData().getSkillLine("rift").setAdaptation(conduit, 0);

    PlayerInteractEvent click = taglockClickOnCraftingTable();

    assertThat(click.useBlock()).isEqualTo(UseResult.DEFAULT);
    assertThat(click.useItem()).isEqualTo(UseResult.DENY);
  }

  @Test
  void aTaglockClickOnASecondChestStillBindsInsteadOfOpeningIt() {
    platform.world().set(2, 64, 0, "chest").blockEntity(new BlockPos(2, 64, 0));
    platform.world().set(4, 64, 0, "chest").blockEntity(new BlockPos(4, 64, 0));
    ItemRef taglock = conduit.makeTaglock(platform.world().blockAt(2, 64, 0).location(), UUID.randomUUID().toString());
    player.inventory().setMainHand(taglock);

    PlayerInteractEvent click = adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK,
        Hand.MAIN_HAND, taglock, platform.world().blockAt(4, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT,
        UseResult.DEFAULT));

    assertThat(click.useBlock()).isEqualTo(UseResult.DENY);
  }

  @Test
  void clicksInTheTicksAfterACaptureNeverTryToBindTheNewTaglock() throws InterruptedException {
    BlockRef chest = capture();

    for (int tick = 1; tick <= 4; tick++) {
      platform.scheduler().advance(1);
      assertThat(conduitClick(chest).useBlock()).isEqualTo(UseResult.DENY);
    }

    assertThat(player.messages()).noneMatch((String line) -> line.contains(SAME.resolve()));
  }

  @Test
  void aHeldCaptureClickNeverTriesToBindAndAFreshClickDoes() throws InterruptedException {
    BlockRef chest = capture();
    for (int tick = 4; tick <= 40; tick += 4) {
      platform.scheduler().advance(4);
      conduitClick(chest);
    }
    assertThat(player.messages()).noneMatch((String line) -> line.contains(SAME.resolve()));

    platform.scheduler().advance((int) (UseDebounce.REPEAT_TICKS + UseDebounce.LATE_TICKS) + 1);
    conduitClick(chest);

    assertThat(player.messages()).anyMatch((String line) -> line.contains(SAME.resolve()));
  }

  /** Sneak-captures a chest with a single plain pearl, then waits past the old 150 ms wall-clock window. */
  private BlockRef capture() throws InterruptedException {
    platform.world().set(2, 64, 0, "chest").blockEntity(new BlockPos(2, 64, 0));
    BlockRef chest = platform.world().blockAt(2, 64, 0);
    player.inventory().setMainHand(new FakeItem(Id.minecraft("ender_pearl"), 1));
    player.setSneaking(true);
    conduitClick(chest);
    assertThat(player.messages()).anyMatch((String line) -> line.contains(Text.key("adapt.rift.conduit.msg_captured").resolve()));
    Thread.sleep(160L);
    return chest;
  }

  private PlayerInteractEvent conduitClick(BlockRef block) {
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND,
        player.inventory().mainHand(), block, BlockFace.WEST, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private PlayerInteractEvent taglockClickOnCraftingTable() {
    platform.world().set(2, 64, 0, "chest").blockEntity(new BlockPos(2, 64, 0));
    platform.world().set(4, 64, 0, "crafting_table");
    ItemRef taglock = conduit.makeTaglock(platform.world().blockAt(2, 64, 0).location(), UUID.randomUUID().toString());
    player.inventory().setMainHand(taglock);
    return adapt.post(new PlayerInteractEvent(player, InteractAction.RIGHT_CLICK_BLOCK, Hand.MAIN_HAND, taglock,
        platform.world().blockAt(4, 64, 0), BlockFace.WEST, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void link(BlockRef a, BlockRef b) throws Exception {
    Method write = RiftConduit.class.getDeclaredMethod("writeLink", BlockRef.class, Loc.class, String.class, UUID.class);
    write.setAccessible(true);
    String linkId = UUID.randomUUID().toString();
    write.invoke(conduit, a, b.location(), linkId, player.uuid());
    write.invoke(conduit, b, a.location(), linkId, player.uuid());
  }

  private void close(BlockRef container) {
    player.openContainer(container);
    adapt.post(new InventoryCloseEvent(player, InventoryKind.CHEST));
    player.closeInventory();
    platform.scheduler().advance(5);
  }

  private static int count(BlockRef container) {
    int total = 0;
    for (ItemRef stack : container.container().contents()) {
      if (stack != null && stack.type().equals(COBBLESTONE)) {
        total += stack.amount();
      }
    }
    return total;
  }
}
