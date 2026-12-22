package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.WandWater;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static art.arcane.adapt.content.mutation.signature.SignatureBench.Y;
import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Architect, third ability: Pier Driver drives Builder's Wand spots on water down to the seabed. */
class PierDriverTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id WATER = Id.minecraft("water");
  private static final int REACH = 6;
  private static final int SPOT_Y = Y - 1;

  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillArchitect.class, "architect");
    sea.bench.player.setSneaking(true);
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  private PierDriver learn(int level) {
    PierDriver driver = sea.ability(AbilitySlot.THIRD, level, PierDriver.class);
    sea.bench.upgrade("architect", MasterBuilder.class, 1);
    return driver;
  }

  /** Open water from the surface spot plane down to a stone seabed {@code depth} blocks below the surface. */
  private void sea(int depth) {
    for (int x = -REACH; x <= REACH; x++) {
      for (int z = -REACH; z <= REACH; z++) {
        sea.bench.world.set(x, SPOT_Y - depth, z, "stone");
        for (int y = SPOT_Y - depth + 1; y <= SPOT_Y; y++) {
          sea.bench.world.set(x, y, z, "water");
        }
      }
    }
  }

  private void stock(int stacks) {
    for (int slot = 0; slot < stacks; slot++) {
      sea.bench.player.inventory().setItem(slot, new FakeItem(STONE, 64));
    }
  }

  private PlayerInteractEvent place() {
    WandWater.aim(sea.bench.player, sea.bench.world.blockAt(0, SPOT_Y, 0), STONE);
    PlayerInteractEvent click = sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.RIGHT_CLICK_AIR,
        Hand.MAIN_HAND, sea.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
    sea.bench.advance(40);
    return click;
  }

  private int stoneAt(int y) {
    int count = 0;
    for (int x = -REACH; x <= REACH; x++) {
      for (int z = -REACH; z <= REACH; z++) {
        count += sea.bench.world.blockAt(x, y, z).type().equals(STONE) ? 1 : 0;
      }
    }
    return count;
  }

  private int stoneBetween(int fromY, int toY) {
    int count = 0;
    for (int y = fromY; y <= toY; y++) {
      count += stoneAt(y);
    }
    return count;
  }

  @Test
  void pilesReachTheSeabedAtLevelOne() {
    learn(1);
    sea(7);
    stock(4);

    PlayerInteractEvent click = place();

    assertThat(click.isCancelled()).isTrue();
    int spots = stoneAt(SPOT_Y);
    assertThat(spots).isGreaterThanOrEqualTo(4);
    assertThat(stoneAt(SPOT_Y - 6)).isEqualTo(4);
    assertThat(sea.bench.world.blockAt(0, SPOT_Y - 6, 0).type()).isEqualTo(STONE);
    assertThat(stoneBetween(SPOT_Y - 6, SPOT_Y)).isEqualTo(spots + 4 * 6);
  }

  @Test
  void aHigherLevelDrivesMorePiles() {
    learn(1);
    sea(7);
    stock(8);
    place();
    int spots = stoneAt(SPOT_Y);
    int atOne = stoneAt(SPOT_Y - 6);

    sea(7);
    sea.bench.kit.learn("seaborne", "architect", AbilitySlot.THIRD, 2);
    place();

    assertThat(atOne).isEqualTo(4);
    assertThat(stoneAt(SPOT_Y - 6)).isEqualTo(Math.min(9, spots)).isGreaterThan(atOne);
  }

  @Test
  void aHigherLevelDrivesDeeper() {
    learn(1);
    sea(30);
    stock(9);
    place();

    assertThat(sea.bench.world.blockAt(0, SPOT_Y - 23, 0).type()).isEqualTo(STONE);
    assertThat(sea.bench.world.blockAt(0, SPOT_Y - 24, 0).type()).isEqualTo(WATER);

    sea(30);
    stock(9);
    sea.bench.kit.learn("seaborne", "architect", AbilitySlot.THIRD, 2);
    place();

    assertThat(sea.bench.world.blockAt(0, SPOT_Y - 29, 0).type()).isEqualTo(STONE);
  }

  @Test
  void everyPileBlockIsPaidFor() {
    learn(1);
    sea(7);
    stock(2);

    place();

    assertThat(sea.bench.count(STONE)).isEqualTo(128 - stoneBetween(SPOT_Y - 6, SPOT_Y));
  }

  @Test
  void aClaimBelowStopsThePiles() {
    learn(1);
    sea(7);
    stock(4);
    Protector claim = new ClaimBelow(SPOT_Y - 3);
    AdaptApi.protection().register(claim);
    try {
      place();
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(stoneAt(SPOT_Y - 2)).isEqualTo(4);
    assertThat(stoneBetween(SPOT_Y - 6, SPOT_Y - 3)).isZero();
  }

  @Test
  void pileBlocksAreRecordedAsPlayerPlacements() {
    learn(1);
    sea(7);
    stock(4);

    place();

    long[] stored = sea.bench.player.data().get(DataKey.adapt("seaborne-architect-pier-driver", DataCodecs.LONG_ARRAY));
    assertThat(stored).hasSize(4 * 7 * 4);
  }

  @Test
  void waterWithTheSeabedRightBelowDrivesNothing() {
    learn(1);
    sea(1);
    stock(1);

    place();

    int spots = stoneAt(SPOT_Y);
    assertThat(spots).isPositive();
    assertThat(sea.bench.count(STONE)).isEqualTo(64 - spots);
    assertThat(sea.bench.player.data().get(DataKey.adapt("seaborne-architect-pier-driver", DataCodecs.LONG_ARRAY)))
        .isNullOrEmpty();
  }

  /** A claim over everything below {@code y}: no placing there. */
  private static final class ClaimBelow implements Protector {
    private final int y;

    ClaimBelow(int y) {
      this.y = y;
    }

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
      return location.blockY() > y || check != ProtectionCheck.BLOCK_PLACE;
    }
  }
}
