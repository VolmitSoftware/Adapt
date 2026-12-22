package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyPayment;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockFace;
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

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Architect, second ability: Mason's Trident lays a square of the off-hand block where it hits. */
class MasonsTridentTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int WALL_X = 6;
  private static final Id SOURCE = Id.adapt("test/masons_trident_supply");

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillArchitect.class, "architect");
    for (int z = -4; z <= 4; z++) {
      for (int y = Y - 4; y <= Y + 4; y++) {
        sea.bench.world.set(WALL_X, y, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    ArchitectSupplyPayment.removeSource(SOURCE);
    sea.close();
  }

  private MasonsTrident learn(int level) {
    MasonsTrident trident = sea.ability(AbilitySlot.SECOND, level, MasonsTrident.class);
    sea.bench.upgrade("architect", MasterBuilder.class, 1);
    return trident;
  }

  private void offHand(String type, int amount) {
    FakeItem item = FakeItem.of(type);
    item.setAmount(amount);
    sea.bench.player.inventory().setOffHand(item);
  }

  private ProjectileHitEvent hitWall() {
    return sea.bench.adapt.post(new ProjectileHitEvent(sea.throwTrident(), null, sea.bench.world.blockAt(WALL_X, Y, 0),
        BlockFace.WEST));
  }

  /** The laid cells in the plane in front of the wall. */
  private List<BlockRef> laid() {
    List<BlockRef> laid = new ArrayList<>();
    for (int z = -4; z <= 4; z++) {
      for (int y = Y - 4; y <= Y + 4; y++) {
        BlockRef cell = sea.bench.world.blockAt(WALL_X - 1, y, z);
        if (cell.type().equals(STONE)) {
          laid.add(cell);
        }
      }
    }
    return laid;
  }

  @Test
  void aThrowAtAFaceLaysAThreeByThreeSquareAtLevelOne() {
    learn(1);
    offHand("stone", 64);

    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).hasSize(9);
    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y + 1, 1).type()).isEqualTo(STONE);
    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y + 2, 0).isAir()).isTrue();
    assertThat(sea.bench.count(STONE)).isEqualTo(64 - 9);
  }

  @Test
  void theSquareGrowsToFiveByFiveAtLevelThree() {
    learn(3);
    offHand("stone", 64);

    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).hasSize(25);
  }

  @Test
  void waterCellsAreFilledToo() {
    learn(1);
    offHand("stone", 64);
    sea.bench.world.set(WALL_X - 1, Y, 0, "water");

    hitWall();
    sea.bench.advance(5);

    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y, 0).type()).isEqualTo(STONE);
    assertThat(laid()).hasSize(9);
  }

  @Test
  void cellsHoldingACreatureOrThePlayerAreSkipped() {
    learn(1);
    offHand("stone", 64);
    sea.zombie(WALL_X - 1D);
    sea.bench.player.teleport(new Loc(sea.bench.world, WALL_X - 0.5D, Y - 1D, 1.5D), TeleportCause.PLUGIN);

    hitWall();
    sea.bench.advance(5);

    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y, 0).isAir()).isTrue();
    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y + 1, 0).isAir()).isTrue();
    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y - 1, 1).isAir()).isTrue();
    assertThat(sea.bench.world.blockAt(WALL_X - 1, Y, 1).isAir()).isTrue();
    assertThat(laid()).hasSize(5);
  }

  @Test
  void claimedCellsAreSkippedAndCostNothing() {
    learn(1);
    offHand("stone", 64);
    Protector claim = new ClaimSouth();
    AdaptApi.protection().register(claim);
    try {
      hitWall();
      sea.bench.advance(5);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(laid()).hasSize(6).allMatch((BlockRef cell) -> cell.z() <= 0);
    assertThat(sea.bench.count(STONE)).isEqualTo(64 - 6);
  }

  @Test
  void blocksComeFromTheInventoryAndSupplyLineRefills() {
    learn(1);
    offHand("stone", 4);
    FakeItem stash = FakeItem.of("stone");
    stash.setAmount(2);
    sea.bench.player.inventory().setItem(5, stash);
    int[] supplied = {0};
    ArchitectSupplyPayment.addSource(SOURCE, (PlayerRef player, ItemRef unit) -> new BuildPayment() {
      @Override
      public @Nullable ItemRef take(ItemRef wanted) {
        supplied[0]++;
        return wanted.copyWithAmount(1);
      }

      @Override
      public void giveBack(ItemRef taken) {
        supplied[0]--;
      }
    });

    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).hasSize(9);
    assertThat(sea.bench.count(STONE)).isZero();
    assertThat(supplied[0]).isEqualTo(3);
  }

  @Test
  void placedBlocksAreRecordedAsPlayerPlacements() {
    learn(1);
    offHand("stone", 64);

    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).hasSize(9);
    long[] stored = sea.bench.player.data().get(DataKey.adapt("seaborne-architect-masons-trident", DataCodecs.LONG_ARRAY));
    assertThat(stored).hasSize(9 * 4);
  }

  @Test
  void aSecondThrowInsideTheCooldownLaysNothing() {
    MasonsTrident trident = learn(1);
    offHand("stone", 64);

    hitWall();
    sea.bench.advance(5);
    assertThat(sea.bench.ready(trident)).isFalse();
    for (int z = -4; z <= 4; z++) {
      for (int y = Y - 4; y <= Y + 4; y++) {
        sea.bench.world.set(WALL_X - 1, y, z, "air");
      }
    }
    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).isEmpty();
  }

  @Test
  void anOffHandThatIsNotABuildingBlockDoesNothing() {
    learn(3);
    offHand("stick", 64);

    hitWall();
    sea.bench.advance(5);

    assertThat(laid()).isEmpty();
  }

  /** A claim over every cell south of z = 0: nothing may be placed there. */
  private static final class ClaimSouth implements Protector {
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
      return check != ProtectionCheck.BLOCK_PLACE || location.blockZ() <= 0;
    }
  }
}
