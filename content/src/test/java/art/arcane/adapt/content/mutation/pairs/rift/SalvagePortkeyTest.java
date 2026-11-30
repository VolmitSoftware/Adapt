package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.rift.RiftAccess;
import art.arcane.adapt.content.item.BoundEnderPearl;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Seaborne, second ability: Salvage Portkey binds a sunken container seen through the water. */
class SalvagePortkeyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillSeaborne.class));
    bench.profile.getData().getSkillLine("rift").setAdaptation(PairAbility.owned(RiftAccess.ID, RiftAccess.class), 1);
    bench.player.setSneaking(true);
    bench.player.moveTo(new Loc(bench.world, 0.5D, SignatureBench.Y, 0.5D, 0F, 90F));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aChestTwentyBlocksDownTheWaterBindsAtTheFirstLevel() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("rift", "seaborne", AbilitySlot.SECOND, SalvagePortkey.class)).isNotNull();
    BlockRef chest = sink("chest", 20);

    click();

    BlockRef bound = BoundEnderPearl.getBlock(bench.player.inventory().mainHand());
    assertThat(bound).isNotNull();
    assertThat(bound.location().blockY()).isEqualTo(chest.location().blockY());
  }

  @Test
  void theTopLevelReachesAWreckFarBelow() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    BlockRef barrel = sink("barrel", 100);

    click();

    assertThat(BoundEnderPearl.getBlock(bench.player.inventory().mainHand()).location().blockY())
        .isEqualTo(barrel.location().blockY());
  }

  @Test
  void aWreckPastTheReachStaysUnbound() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 1);
    sink("chest", 40);

    click();

    assertThat(BoundEnderPearl.getBlock(bench.player.inventory().mainHand())).isNull();
  }

  @Test
  void aChestOnDryLandIsNotSunken() {
    bench.ability("rift", "seaborne", AbilitySlot.SECOND, 3);
    bench.world.set(new BlockPos(0, SignatureBench.Y - 10, 0), FakeBlockState.of("chest"));

    click();

    assertThat(BoundEnderPearl.getBlock(bench.player.inventory().mainHand())).isNull();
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

  private void click() {
    ItemRef portkey = BoundEnderPearl.create(new BoundEnderPearl.Data(null));
    bench.player.holding(portkey);
    bench.adapt.post(new PlayerInteractEvent(bench.player, InteractAction.LEFT_CLICK_AIR, Hand.MAIN_HAND, portkey, null,
        null, null, UseResult.DENY, UseResult.DEFAULT));
  }
}
