package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftAccess;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Seaborne, second ability: Salvage Portkey opens a sunken container seen through the water. */
class SalvagePortkeyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSeaborne.class));
    bench.profile.getData().getSkillLine("rift").setAdaptation(PairAbility.owned(RiftAccess.ID, RiftAccess.class), 1);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 90F));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChestTwentyBlocksDownTheWaterOpensAtTheFirstLevel() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "seaborne", AbilitySlot.SECOND, SalvagePortkey.class)).isNotNull();
    BlockRef chest = sink("chest", 20);
    ItemRef portkey = portkey(3);

    rightClick(portkey);
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).contains(chest);
    assertThat(BoundEnderPearl.getBlock(bench.player.inventory().mainHand())).isNull();
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(3);
  }

  @Test
  void breakingTheWreckWhileItIsOpenClosesTheView() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    BlockRef chest = sink("chest", 20);
    rightClick(portkey(1));
    bench.advance(2);
    assertThat(bench.player.openContainerBlock()).contains(chest);

    bench.adapt.post(new BlockBreakEvent(bench.platform.player("Diver", 0.5D, SignatureBench.Y - 19D, 0.5D), chest, true, 0));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void theTopLevelReachesAWreckFarBelow() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    BlockRef barrel = sink("barrel", 100);

    rightClick(portkey(1));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).contains(barrel);
  }

  @Test
  void aWreckPastTheReachStaysShut() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    sink("chest", 40);

    rightClick(portkey(1));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void aChestOnDryLandIsNotSunken() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 10, 0), FakeBlockState.of("chest"));

    rightClick(portkey(1));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void aChestBesideACanalSeenThroughAirStaysShut() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 10, 0), FakeBlockState.of("chest"));
    bench.world.set(new BlockPos(1, SignatureBench.Y - 10, 0), FakeBlockState.of("water"));

    rightClick(portkey(1));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void aBoundPortkeyAimedAwayFromWaterIsLeftToOpenItsOwnChest() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(5, SignatureBench.Y, 5), FakeBlockState.of("chest"));
    BlockRef own = bench.world.blockAt(5, SignatureBench.Y, 5);

    rightClick(BoundEnderPearl.withData(own));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).contains(own);
  }

  @Test
  void aProtectedWreckDoesNotOpen() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    sink("chest", 20);
    bench.platform.protection().deny(true);

    rightClick(portkey(1));
    bench.advance(2);

    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  @Test
  void sneakLeftClickNoLongerBinds() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    sink("chest", 20);
    bench.player.setSneaking(true);
    ItemRef portkey = portkey(1);

    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, portkey, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
    bench.advance(2);

    assertThat(BoundEnderPearl.getBlock(bench.player.inventory().mainHand())).isNull();
    assertThat(bench.player.openContainerBlock()).isEmpty();
  }

  private BlockRef sink(String type, int depth) {
    int bottom = SignatureBench.Y - depth;
    for (int y = bottom + 1; y < SignatureBench.Y; y++) {
      bench.world.set(new BlockPos(0, y, 0), FakeBlockState.of("water"));
    }
    BlockPos at = new BlockPos(0, bottom, 0);
    bench.world.set(at, FakeBlockState.of(type));
    return bench.world.blockAt(new Loc(bench.world, 0D, bottom, 0D));
  }

  private ItemRef portkey(int amount) {
    ItemRef portkey = BoundEnderPearl.create(new BoundEnderPearl.Data(null));
    portkey.setAmount(amount);
    return portkey;
  }

  private PlayerInteractEvent rightClick(ItemRef portkey) {
    bench.player.holding(portkey);
    return bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        bench.player.inventory().mainHand(), null, null, null, UseResult.DENY, UseResult.DEFAULT));
  }

  @Test
  void theWreckOpensWithItsOwnSoundAndItsBlockInTheCue() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    sink("barrel", 10);

    try (RiftCueSpy cues = new RiftCueSpy()) {
      rightClick(portkey(1));
      bench.advance(2);

      assertThat(cues.named("salvage_portkey")).singleElement()
          .satisfies((RiftCueSpy.Sent sent) -> assertThat(sent.args().id("block", null)).isEqualTo(Id.minecraft("barrel")));
    }
    assertThat(bench.player.heardSounds()).contains(Id.minecraft("block.barrel.open"))
        .doesNotContain(Id.minecraft("block.ender_chest.close"));
  }

  @Test
  void aChestOpensLikeAChest() {
    assertThat(SalvagePortkey.openSound(Id.minecraft("chest"))).isEqualTo(Id.minecraft("block.chest.open"));
    assertThat(SalvagePortkey.openSound(Id.minecraft("barrel"))).isEqualTo(Id.minecraft("block.barrel.open"));
  }
}
