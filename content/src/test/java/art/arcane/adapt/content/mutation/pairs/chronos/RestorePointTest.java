package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.BuildBatch;
import art.arcane.adapt.api.world.BuildBatches;
import art.arcane.adapt.api.world.BuildPayment;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.ArchitectScaffolder;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakePlayer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Chronos leading Architect, first ability: Restore Point marks a site and later puts it back as it was. */
class RestorePointTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DIRT = Id.minecraft("dirt");

  @TempDir
  Path data;

  private SignatureBench bench;
  private BlockRef target;
  private Clock clock;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillChronos.class, SkillArchitect.class));
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(bench.adapt.core(), "systemClock", clock);
    target = set(2, Y - 1, 2, "stone");
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void blocksYouPlacedSinceTheMarkReturnAsItems() {
    learn(1);
    assertThat(gesture().isCancelled()).isTrue();
    BlockRef first = place(bench.player, 3, Y, 3, STONE);
    BlockRef second = place(bench.player, 3, Y + 1, 3, STONE);

    gesture();
    bench.advance(10);

    assertThat(first.isAir()).isTrue();
    assertThat(second.isAir()).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(2);
  }

  @Test
  void aLevelOneSiteDoesNotReachTwelveBlocksOut() {
    learn(1);
    gesture();
    BlockRef outside = place(bench.player, 14, Y, 2, STONE);
    place(bench.player, 3, Y, 3, STONE);

    gesture();
    bench.advance(10);

    assertThat(outside.type()).isEqualTo(STONE);
  }

  @Test
  void aLevelThreeSiteDoes() {
    learn(3);
    gesture();
    bench.advance(10);
    BlockRef inside = place(bench.player, 14, Y, 2, STONE);

    gesture();
    bench.advance(10);

    assertThat(inside.isAir()).isTrue();
  }

  @Test
  void withoutAClockTheGestureDoesNothing() {
    learn(3);
    bench.player.setSneaking(true);
    bench.player.holding(FakeItem.empty());
    aim();

    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));

    assertThat(swap.isCancelled()).isFalse();
    BlockRef placed = place(bench.player, 3, Y, 3, STONE);
    gesture();
    bench.advance(10);
    assertThat(placed.type()).isEqualTo(STONE);
  }

  @Test
  void anotherPlayersBlocksInsideTheCubeAreLeftAlone() {
    learn(1);
    FakePlayer other = bench.platform.player("Neighbour", 6.5D, Y, 6.5D);
    gesture();
    BlockRef theirs = place(other, 4, Y, 4, STONE);
    BlockRef mine = place(bench.player, 3, Y, 3, STONE);

    gesture();
    bench.advance(10);

    assertThat(theirs.type()).isEqualTo(STONE);
    assertThat(mine.isAir()).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(1);
  }

  @Test
  void restorationRebuiltBlocksReturnNothing() {
    learn(1);
    TimeLord lord = bench.upgrade("chronos", TimeLord.class, 1);
    gesture();
    BlockRef rebuilt = bench.world.blockAt(4, Y, 4);
    assertThat(BuildBatches.start(BuildBatch.of(lord, bench.player).payFrom(new Restitution())
        .place(rebuilt, FakeBlockState.of("stone"), new FakeItem(STONE, 1)).build())).isTrue();
    bench.advance(5);
    assertThat(rebuilt.type()).isEqualTo(STONE);
    BlockRef mine = place(bench.player, 3, Y, 3, STONE);

    gesture();
    bench.advance(10);

    assertThat(mine.isAir()).isTrue();
    assertThat(rebuilt.type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isEqualTo(1);
  }

  @Test
  void lentAndTemporaryBlocksAreIgnored() {
    RestorePoint ability = learn(1);
    TemporaryTerrain terrain = new TemporaryTerrain(ability, "restore-point-test");
    terrain.start();
    try {
      TemporaryTerrain.Lease before = terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(
          bench.world.blockAt(5, Y, 5), FakeBlockState.of("stone"))), 1000, TemporaryTerrain.Rules.standard());
      assertThat(before).isNotNull();
      gesture();
      before.release();
      TemporaryTerrain.Lease lent = terrain.place(bench.player, List.of(new TemporaryTerrain.BlockChange(
          bench.world.blockAt(4, Y, 4), FakeBlockState.of("stone"))), 1000, TemporaryTerrain.Rules.standard());
      assertThat(lent).isNotNull();
      BlockRef mine = place(bench.player, 3, Y, 3, STONE);
      bench.player.inventory().addItem(new FakeItem(STONE, 4));

      gesture();
      bench.advance(10);

      assertThat(mine.isAir()).isTrue();
      assertThat(bench.world.blockAt(4, Y, 4).type()).isEqualTo(STONE);
      assertThat(TemporaryBlocks.isHeld(bench.world.blockAt(4, Y, 4))).isTrue();
      assertThat(bench.world.blockAt(5, Y, 5).isAir()).isTrue();
      assertThat(bench.count(STONE)).isEqualTo(5);
    } finally {
      terrain.stop();
    }
  }

  @Test
  void liveScaffoldsAreSkipped() {
    learn(1);
    bench.upgrade("architect", Skyhook.class, 1);
    ArchitectScaffolder scaffolder = (ArchitectScaffolder) bench.registry.getAdaptation(ArchitectScaffolder.ID);
    gesture();
    bench.player.setSneaking(true);
    BlockRef scaffold = place(bench.player, 4, Y, 4, DIRT);
    bench.player.setSneaking(false);
    assertThat(scaffolder.isScaffold(scaffold)).isTrue();
    BlockRef mine = place(bench.player, 3, Y, 3, STONE);

    gesture();
    bench.advance(10);

    assertThat(mine.isAir()).isTrue();
    assertThat(scaffold.type()).isEqualTo(DIRT);
    assertThat(bench.count(DIRT)).isZero();
  }

  @Test
  void missingBlocksArePaidFromInventory() {
    learn(1);
    BlockRef wall = set(3, Y, 3, "stone");
    gesture();
    bench.breakBlock(wall);
    bench.world.set(wall.pos(), FakeBlockState.of("air"));
    bench.player.inventory().addItem(new FakeItem(STONE, 1));

    gesture();
    bench.advance(10);

    assertThat(wall.type()).isEqualTo(STONE);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void aMissingBlockNobodyCanPayForIsSkipped() {
    learn(1);
    BlockRef wall = set(3, Y, 3, "stone");
    BlockRef other = set(3, Y + 1, 3, "stone");
    gesture();
    bench.world.set(wall.pos(), FakeBlockState.of("air"));
    bench.world.set(other.pos(), FakeBlockState.of("air"));
    bench.player.inventory().addItem(new FakeItem(STONE, 1));

    gesture();
    bench.advance(10);

    assertThat(bench.placed(STONE, List.of(wall, other))).isEqualTo(1);
    assertThat(bench.count(STONE)).isZero();
  }

  @Test
  void occupiedCellsAreSkipped() {
    learn(1);
    BlockRef wall = set(3, Y, 3, "stone");
    gesture();
    bench.world.set(wall.pos(), FakeBlockState.of("dirt"));
    bench.player.inventory().addItem(new FakeItem(STONE, 1));

    gesture();
    bench.advance(10);

    assertThat(wall.type()).isEqualTo(DIRT);
    assertThat(bench.count(STONE)).isEqualTo(1);
    assertThat(bench.count(DIRT)).isZero();
  }

  @Test
  void propertyNeverReturnsMoreThanWasPaid() {
    learn(1);
    FakePlayer other = bench.platform.player("Neighbour", 6.5D, Y, 6.5D);
    gesture();
    for (int x = 0; x < 5; x++) {
      place(bench.player, x, Y, 0, STONE);
    }
    BlockRef swapped = bench.world.blockAt(0, Y, 0);
    bench.world.set(swapped.pos(), FakeBlockState.of("diamond_block"));
    BlockRef rebroken = bench.world.blockAt(1, Y, 0);
    bench.breakBlock(rebroken);
    bench.world.set(rebroken.pos(), FakeBlockState.of("air"));
    place(other, 1, Y, 0, STONE);

    gesture();
    bench.advance(10);

    assertThat(bench.count(STONE)).isEqualTo(3);
    assertThat(bench.count(Id.minecraft("diamond_block"))).isZero();
    assertThat(swapped.type()).isEqualTo(Id.minecraft("diamond_block"));
    assertThat(rebroken.type()).isEqualTo(STONE);
  }

  @Test
  void protectedBlocksAreUntouched() {
    learn(1);
    BlockRef wall = set(8, Y, 3, "stone");
    gesture();
    bench.world.set(wall.pos(), FakeBlockState.of("air"));
    BlockRef guarded = place(bench.player, 7, Y, 3, STONE);
    BlockRef open = place(bench.player, 3, Y, 3, STONE);
    bench.player.inventory().addItem(new FakeItem(STONE, 1));
    Protector deny = new DenyEastOf(6D);
    AdaptApi.protection().register(deny);
    try {
      gesture();
      bench.advance(10);
    } finally {
      AdaptApi.protection().unregister(deny);
    }

    assertThat(open.isAir()).isTrue();
    assertThat(guarded.type()).isEqualTo(STONE);
    assertThat(wall.isAir()).isTrue();
    assertThat(bench.count(STONE)).isEqualTo(2);
  }

  @Test
  void aSecondMarkWaitsForTheCooldown() {
    learn(1);
    gesture();
    BlockRef mine = place(bench.player, 3, Y, 3, STONE);
    BlockRef far = set(40, Y - 1, 40, "stone");
    aimAt(far);
    gesture(false);

    gesture();
    bench.advance(10);

    assertThat(mine.isAir()).isTrue();
  }

  @Test
  void aMarkRunsOutAfterItsTime() {
    learn(1);
    gesture();
    BlockRef mine = place(bench.player, 3, Y, 3, STONE);
    clock.advance(30L * 60_000L + 1L);

    gesture();
    bench.advance(10);

    assertThat(mine.type()).isEqualTo(STONE);
  }

  private RestorePoint learn(int level) {
    bench.ability("chronos", "architect", AbilitySlot.FIRST, level);
    return bench.handler("chronos", "architect", AbilitySlot.FIRST, RestorePoint.class);
  }

  private PlayerSwapHandItemsEvent gesture() {
    return gesture(true);
  }

  private PlayerSwapHandItemsEvent gesture(boolean aimTarget) {
    if (aimTarget) {
      aim();
    }
    bench.player.setSneaking(true);
    bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
    PlayerSwapHandItemsEvent swap = bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player,
        bench.player.inventory().mainHand(), bench.player.inventory().offHand()));
    bench.player.setSneaking(false);
    return swap;
  }

  private void aim() {
    aimAt(target);
  }

  private void aimAt(BlockRef block) {
    bench.player.setLastTwoTargetBlocks(List.of(bench.world.blockAt(block.x(), block.y() + 1, block.z()), block));
  }

  private BlockRef set(int x, int y, int z, String type) {
    bench.world.set(new BlockPos(x, y, z), FakeBlockState.of(type));
    return bench.world.blockAt(x, y, z);
  }

  /** A hand placement the server already paid for, as the place event reports it. */
  private BlockRef place(FakePlayer player, int x, int y, int z, Id type) {
    BlockRef block = set(x, y, z, type.path());
    bench.adapt.post(new BlockPlaceEvent(player, block, FakeBlockState.of("air"), bench.world.blockAt(x, y - 1, z),
        new FakeItem(type, 1), Hand.MAIN_HAND));
    return block;
  }

  private static final class Clock implements AdaptClock {
    private long millis;

    private Clock(long millis) {
      this.millis = millis;
    }

    void advance(long by) {
      millis += by;
    }

    @Override
    public long millis() {
      return millis;
    }

    @Override
    public long tick() {
      return millis / 50L;
    }
  }

  /** Time Lord's restoration pays its rebuilds from a ledger, never from the player's own supplies. */
  private static final class Restitution implements BuildPayment {
    @Override
    public @Nullable ItemRef take(ItemRef unit) {
      return new FakeItem(unit.type(), 1);
    }

    @Override
    public void giveBack(ItemRef taken) {
    }
  }

  /** Refuses every check east of a line. */
  private record DenyEastOf(double x) implements Protector {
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
      return location == null || location.x() <= x;
    }
  }
}
