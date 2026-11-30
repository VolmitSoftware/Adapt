package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Architect, second ability: Conduit Supply refills your last block from your linked chest. */
class ConduitSupplyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef home;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
    RiftConduitLinks.learnConduit(bench);
    home = RiftConduitLinks.block(bench, "chest", 200, SignatureBench.Y, 0);
    BlockRef far = RiftConduitLinks.block(bench, "chest", 400, SignatureBench.Y, 0);
    RiftConduitLinks.link(bench, home, far, bench.player.uuid());
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theLastBlockRefillsFromTheLinkedChestBackHome() {
    bench.ability("rift", "architect", AbilitySlot.SECOND, 1);
    bench.upgrade("architect", MasterBuilder.class, 1);
    assertThat(bench.handler("rift", "architect", AbilitySlot.SECOND, ConduitSupply.class)).isNotNull();
    RiftConduitLinks.close(bench, home);
    bench.advance(2);
    home.container().setItem(4, new FakeItem(FakeItem.of("stone").type(), 40));

    placeLast();

    assertThat(bench.player.inventory().mainHand().type()).isEqualTo(FakeItem.of("stone").type());
    assertThat(bench.player.inventory().mainHand().amount()).isEqualTo(40);
    assertThat(home.container().item(4).isEmpty()).isTrue();
  }

  @Test
  void theTopLevelTriplesSupplyLinesBudgetFromHome() {
    bench.ability("rift", "architect", AbilitySlot.SECOND, 3);
    bench.upgrade("architect", MasterBuilder.class, 1);
    RiftConduitLinks.close(bench, home);
    bench.advance(2);
    ArchitectSupplyLine supplyLine = PairAbility.owned(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    int budget = supplyLine.getRefillsPerMinute(supplyLine.getLevelPercent(3));

    assertThat(refillsUntilDry()).isEqualTo(budget * 3);
  }

  @Test
  void aChestSomeoneElseLinkedIsNeverHome() {
    bench.ability("rift", "architect", AbilitySlot.SECOND, 3);
    bench.upgrade("architect", MasterBuilder.class, 1);
    BlockRef foreign = RiftConduitLinks.block(bench, "chest", 210, SignatureBench.Y, 0);
    RiftConduitLinks.link(bench, foreign, RiftConduitLinks.block(bench, "chest", 410, SignatureBench.Y, 0), UUID.randomUUID());
    RiftConduitLinks.close(bench, foreign);
    bench.advance(2);
    foreign.container().setItem(0, new FakeItem(FakeItem.of("stone").type(), 40));

    placeLast();

    assertThat(bench.player.inventory().mainHand().isEmpty()).isTrue();
  }

  private int refillsUntilDry() {
    int refills = 0;
    for (int attempt = 0; attempt < 200; attempt++) {
      home.container().setItem(0, new FakeItem(FakeItem.of("stone").type(), 2));
      placeLast();
      if (bench.player.inventory().mainHand().isEmpty()) {
        return refills;
      }
      refills++;
    }
    return refills;
  }

  private void placeLast() {
    bench.player.inventory().setMainHand(FakeItem.empty());
    BlockRef placed = bench.world.blockAt(new Loc(bench.world, 1D, SignatureBench.Y, 0D));
    bench.adapt.post(new BlockPlaceEvent(bench.player, placed, FakeBlockState.of("air"), placed,
        new FakeItem(FakeItem.of("stone").type(), 1), Hand.MAIN_HAND));
    bench.advance(6);
  }
}
