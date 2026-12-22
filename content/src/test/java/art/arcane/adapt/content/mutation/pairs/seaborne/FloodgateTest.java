package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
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

/** Seaborne leading Architect, first ability: Floodgate drains or floods a chalked rectangle. */
class FloodgateTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final Id WATER = Id.minecraft("water");
  private static final int WAND_SLOT = 8;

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

  private Floodgate learn(int level) {
    Floodgate floodgate = sea.ability(AbilitySlot.FIRST, level, Floodgate.class);
    sea.bench.upgrade("architect", MasterBuilder.class, 1);
    return floodgate;
  }

  /** A bay {@code reach} blocks round the origin: a stone floor under three layers of water. */
  private void bay(int reach) {
    for (int x = -reach; x <= reach; x++) {
      for (int z = -reach; z <= reach; z++) {
        sea.bench.world.set(x, Y - 4, z, "stone");
        for (int y = Y - 3; y <= Y - 1; y++) {
          sea.bench.world.set(x, y, z, "water");
        }
      }
    }
  }

  /** A finished box guide from {@code -half} to {@code half} on a hotbar wand. */
  private void chalk(int half) {
    chalk(-half, -half, half, half, Y - 1);
  }

  private void chalk(int minX, int minZ, int maxX, int maxZ, int y) {
    ItemRef wand = ChalkWandItem.create(ChalkWandItem.Mode.CUBE);
    ChalkWandItem.writePlan(wand, new ChalkWandItem.Plan(sea.bench.world.uid(),
        java.util.List.of(new ChalkWandItem.Point(minX, y, minZ), new ChalkWandItem.Point(maxX, y, maxZ)), ChalkWandItem.Plane.XZ));
    sea.bench.player.inventory().setItem(WAND_SLOT, wand);
  }

  private PlayerInteractEvent use(String bucket) {
    sea.bench.player.holding(FakeItem.of(bucket));
    return sea.bench.adapt.post(new PlayerInteractEvent(sea.bench.player, InteractAction.RIGHT_CLICK_AIR, Hand.MAIN_HAND,
        sea.bench.player.inventory().mainHand(), null, null, null, UseResult.DEFAULT, UseResult.DEFAULT));
  }

  private void walls(int amount) {
    FakeItem stone = FakeItem.of("stone");
    stone.setAmount(amount);
    sea.bench.player.inventory().setOffHand(stone);
  }

  private int count(Id type, int half, int fromY, int toY) {
    int count = 0;
    for (int x = -half; x <= half; x++) {
      for (int z = -half; z <= half; z++) {
        for (int y = fromY; y <= toY; y++) {
          count += sea.bench.world.blockAt(x, y, z).type().equals(type) ? 1 : 0;
        }
      }
    }
    return count;
  }

  private int stones() {
    return sea.bench.count(STONE);
  }

  @Test
  void drainEmptiesTheFootprintToTheFloor() {
    learn(1);
    bay(6);
    chalk(2);
    walls(64);

    PlayerInteractEvent click = use("bucket");
    sea.bench.advance(20);

    assertThat(click.isCancelled()).isTrue();
    assertThat(count(WATER, 2, Y - 3, Y - 1)).isZero();
    assertThat(count(Id.minecraft("air"), 1, Y - 3, Y - 1)).isEqualTo(27);
    assertThat(sea.bench.world.blockAt(0, Y - 4, 0).type()).isEqualTo(STONE);
    assertThat(sea.bench.world.blockAt(3, Y - 2, 0).type()).isEqualTo(WATER);
  }

  @Test
  void openEdgeCellsGetTheOffHandBlock() {
    learn(1);
    bay(6);
    chalk(2);
    walls(64);

    use("bucket");
    sea.bench.advance(20);

    int edge = 16 * 3;
    assertThat(count(STONE, 2, Y - 3, Y - 1) - count(STONE, 1, Y - 3, Y - 1)).isEqualTo(edge);
    assertThat(sea.bench.player.inventory().offHand().amount()).isEqualTo(64 - edge);
  }

  @Test
  void anEnclosedPoolDrainsWithoutWalls() {
    learn(1);
    bay(1);
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        if (Math.abs(x) == 2 || Math.abs(z) == 2) {
          for (int y = Y - 3; y <= Y - 1; y++) {
            sea.bench.world.set(x, y, z, "stone");
          }
        }
      }
    }
    chalk(1);

    use("bucket");
    sea.bench.advance(20);

    assertThat(count(WATER, 1, Y - 3, Y - 1)).isZero();
    assertThat(count(Id.minecraft("air"), 1, Y - 3, Y - 1)).isEqualTo(27);
  }

  @Test
  void drainStopsWhenWallsRunOut() {
    learn(1);
    bay(6);
    chalk(2);
    walls(10);

    use("bucket");
    sea.bench.advance(20);

    assertThat(stones()).isZero();
    assertThat(sea.bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(WATER);
    assertThat(count(WATER, 1, Y - 3, Y - 3)).isEqualTo(9);
  }

  @Test
  void aMissingWallBlockRefusesTheJob() {
    learn(1);
    bay(6);
    chalk(2);

    use("bucket");
    sea.bench.advance(20);

    assertThat(count(WATER, 2, Y - 3, Y - 1)).isEqualTo(75);
  }

  @Test
  void claimedCellsAreSkippedAndTheJobGoesOn() {
    learn(1);
    bay(6);
    chalk(2);
    walls(64);
    Protector claim = new ClaimAtX(0);
    AdaptApi.protection().register(claim);
    try {
      use("bucket");
      sea.bench.advance(20);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(sea.bench.world.blockAt(0, Y - 2, 0).type()).isEqualTo(WATER);
    assertThat(sea.bench.world.blockAt(0, Y - 2, 2).type()).isEqualTo(WATER);
    assertThat(sea.bench.world.blockAt(1, Y - 2, 0).isAir()).isTrue();
    assertThat(sea.bench.world.blockAt(-1, Y - 3, 1).isAir()).isTrue();
  }

  @Test
  void floodFillsToEyeLevel() {
    learn(1);
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        sea.bench.world.set(x, Y - 1, z, "stone");
      }
    }
    chalk(-2, -2, 2, 2, Y);

    use("water_bucket");
    sea.bench.advance(20);

    int eye = (int) Math.floor(sea.bench.player.eyeLocation().y());
    assertThat(count(WATER, 2, Y, eye)).isEqualTo(25 * (eye - Y + 1));
    assertThat(count(WATER, 2, eye + 1, eye + 1)).isZero();
    assertThat(sea.bench.world.blockAt(0, Y - 1, 0).type()).isEqualTo(STONE);
  }

  @Test
  void aRectangleTooWideForTheLevelIsRefusedAndTheNextLevelTakesIt() {
    learn(1);
    bay(12);
    chalk(10);
    walls(64);
    FakeItem more = FakeItem.of("stone");
    more.setAmount(64);
    sea.bench.player.inventory().setItem(1, more.copy());
    sea.bench.player.inventory().setItem(2, more.copy());
    sea.bench.player.inventory().setItem(3, more.copy());
    sea.bench.player.inventory().setItem(4, more.copy());

    use("bucket");
    sea.bench.advance(40);
    assertThat(count(WATER, 10, Y - 3, Y - 1)).isEqualTo(21 * 21 * 3);

    sea.bench.kit.learn("seaborne", "architect", AbilitySlot.FIRST, 2);
    use("bucket");
    sea.bench.advance(80);
    assertThat(count(WATER, 10, Y - 3, Y - 1)).isZero();
  }

  @Test
  void theCooldownStartsWhenTheJobFinishes() throws InterruptedException {
    Floodgate floodgate = learn(1);
    floodgate.getConfig().cooldownAfterJobMillis = 300L;
    floodgate.getConfig().blocksPerTick = 1;
    bay(6);
    chalk(2);
    walls(64);

    use("bucket");
    Thread.sleep(450L);
    sea.bench.advance(200);
    assertThat(count(WATER, 2, Y - 3, Y - 1)).isZero();
    bay(6);
    walls(64);

    use("bucket");
    sea.bench.advance(200);
    assertThat(count(WATER, 1, Y - 3, Y - 1)).isEqualTo(27);

    Thread.sleep(450L);
    walls(64);
    use("bucket");
    sea.bench.advance(200);
    assertThat(count(WATER, 1, Y - 3, Y - 1)).isZero();
  }

  @Test
  void workNeverExceedsTheBlocksPerTick() {
    Floodgate floodgate = learn(1);
    floodgate.getConfig().blocksPerTick = 8;
    bay(6);
    chalk(2);
    walls(64);

    use("bucket");
    int last = count(WATER, 2, Y - 3, Y - 1);
    for (int tick = 0; tick < 12; tick++) {
      sea.bench.advance(1);
      int now = count(WATER, 2, Y - 3, Y - 1);
      assertThat(last - now).isBetween(0, 8);
      last = now;
    }
  }

  @Test
  void aBucketOutsideTheRectangleDoesNothing() {
    learn(1);
    bay(6);
    chalk(10, 10, 14, 14, Y - 1);
    walls(64);

    PlayerInteractEvent click = use("bucket");
    sea.bench.advance(20);

    assertThat(click.isCancelled()).isFalse();
    assertThat(stones()).isEqualTo(64);
  }

  /** A claim over the column x = {@code x}: no breaking or placing there. */
  private static final class ClaimAtX implements Protector {
    private final int x;

    ClaimAtX(int x) {
      this.x = x;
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
      return location.blockX() != x || (check != ProtectionCheck.BLOCK_BREAK && check != ProtectionCheck.BLOCK_PLACE);
    }
  }
}
