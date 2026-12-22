package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.mockito.invocation.InvocationOnMock;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;

/** Herbalism leading Excavation, third ability: Rootway travels through soil, roots and trunks, paid with loam. */
class RootwayTest {
  private static final int Y = HerbalismExcavationBench.Y;

  @TempDir
  Path data;

  private HerbalismExcavationBench pair;
  private FakePlayer player;

  @BeforeEach
  void start() {
    pair = new HerbalismExcavationBench(data);
    player = pair.bench.player;
    pair.floor("dirt", -1, 30);
    pair.bench.upgrade("excavation", Landshaper.class, 1);
  }

  @AfterEach
  void stop() {
    pair.close();
  }

  private Rootway learn(int level) {
    return pair.learn(AbilitySlot.THIRD, level, Rootway.class);
  }

  private PlayerSwapHandItemsEvent swap() {
    player.setSneaking(true);
    return pair.bench.adapt.post(new PlayerSwapHandItemsEvent(player, player.inventory().mainHand(),
        player.inventory().offHand()));
  }

  private void wall(int z, String feet, String head) {
    for (int x = -1; x <= 1; x++) {
      pair.bench.world.set(x, Y, z, feet);
      pair.bench.world.set(x, Y + 1, z, head);
    }
  }

  @Test
  void itSurfacesTwelveBlocksAheadAtLevelOne() {
    learn(1);

    PlayerSwapHandItemsEvent e = swap();

    assertThat(e.isCancelled()).isTrue();
    assertThat(player.location().blockZ()).isEqualTo(12);
  }

  @Test
  void aHigherLevelTravelsFarther() {
    learn(3);

    swap();

    assertThat(player.location().blockZ()).isEqualTo(24);
  }

  @Test
  void itPassesNaturalSoilRootsLogsAndLeaves() {
    learn(1);
    wall(4, "dirt", "oak_log");
    wall(5, "mangrove_roots", "oak_leaves");
    wall(6, "sand", "gravel");

    try (HerbalismCueSpy cues = new HerbalismCueSpy()) {
      swap();
      assertThat(cues.named(Rootway.CUE)).hasSize(2);
    }

    assertThat(player.location().blockZ()).isEqualTo(12);
  }

  @Test
  void stoneStopsIt() {
    learn(1);
    wall(6, "stone", "stone");

    swap();

    assertThat(player.location().blockZ()).isEqualTo(5);
  }

  @Test
  void placedBlocksStopIt() {
    learn(1);
    wall(6, "dirt", "dirt");

    try (MockedStatic<XpProvenance> provenance = mockStatic(XpProvenance.class, CALLS_REAL_METHODS)) {
      provenance.when(() -> XpProvenance.isPlayerPlaced(any(BlockRef.class)))
          .thenAnswer((InvocationOnMock call) -> call.<BlockRef>getArgument(0).z() == 6);
      swap();
    }

    assertThat(player.location().blockZ()).isEqualTo(5);
  }

  @Test
  void eachBlockNeedsBreakPermission() {
    learn(1);
    wall(6, "dirt", "dirt");
    BlockRef claimed = pair.bench.world.blockAt(0, Y, 6);
    Protector claim = refusing(claimed);
    AdaptApi.protection().register(claim);
    try {
      swap();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(player.location().blockZ()).isEqualTo(5);
  }

  @Test
  void theArrivalGoesThroughAdmitPredicted() {
    learn(1);
    Loc start = player.location();

    try (MockedStatic<RiftBlink> blink = mockStatic(RiftBlink.class, CALLS_REAL_METHODS)) {
      blink.when(() -> RiftBlink.admitPredicted(any(Adaptation.class), any(PlayerRef.class), any(Loc.class),
          any(Loc.class))).thenReturn(null);
      swap();
    }

    assertThat(player.location().blockZ()).isEqualTo(start.blockZ());
    assertThat(player.foodLevel()).isEqualTo(20);
  }

  @Test
  void loamPaysWhenTheBankHoldsEnough() {
    learn(1);
    EarthenGut gut = pair.gut(1);
    gut.bank(player, 6);

    swap();

    assertThat(gut.loam(player)).isEqualTo(2);
    assertThat(player.foodLevel()).isEqualTo(20);
  }

  @Test
  void foodPaysWhenTheBankIsShort() {
    learn(1);
    EarthenGut gut = pair.gut(1);
    gut.bank(player, 3);

    swap();

    assertThat(player.location().blockZ()).isEqualTo(12);
    assertThat(gut.loam(player)).isEqualTo(3);
    assertThat(player.foodLevel()).isEqualTo(18);
  }

  @Test
  void theCooldownBlocksASecondTravel() {
    learn(1);
    swap();
    int after = player.location().blockZ();

    PlayerSwapHandItemsEvent again = swap();

    assertThat(again.isCancelled()).isFalse();
    assertThat(player.location().blockZ()).isEqualTo(after);
  }

  @Test
  void withoutAShovelNothingHappens() {
    learn(1);
    player.holding(new FakeItem(Id.minecraft("stick"), 1));

    swap();

    assertThat(player.location().blockZ()).isZero();
  }

  private static Protector refusing(BlockRef at) {
    return new Protector() {
      @Override
      public String name() {
        return "claims";
      }

      @Override
      public boolean enabledByDefault() {
        return true;
      }

      @Override
      public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, EntityRef victim, Id adaptation) {
        return check != ProtectionCheck.BLOCK_BREAK || location.blockX() != at.x() || location.blockY() != at.y()
            || location.blockZ() != at.z();
      }
    };
  }
}
