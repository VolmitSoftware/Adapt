package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.api.world.TemporaryBlocks;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRanged;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Ranged leading Architect, third ability: Watchtower lifts the archer on a temporary column topped with a parapet. */
class WatchtowerTest {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;
  private static final int X = 8;
  private static final int Z = 8;
  private static final double GRAVITY = 0.08D;
  private static final double DRAG = 0.98D;

  @TempDir
  Path data;

  private SignatureBench bench;
  private final List<Float> landings = new ArrayList<>();

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRanged.class, SkillArchitect.class));
    new Archery(bench);
    for (int x = 0; x <= 15; x++) {
      for (int z = 0; z <= 15; z++) {
        bench.world.set(new BlockPos(x, Y - 1, z), FakeBlockState.of("stone"));
      }
    }
    bench.player.moveTo(new Loc(bench.world, X + 0.5D, Y, Z + 0.5D, 0F, 0F));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theKeyWithABowOnTheGroundBuildsATowerOfTheLevelsHeight() {
    learn(1);
    PlayerSwapHandItemsEvent press = press();
    ride(40);

    assertThat(press.isCancelled()).isTrue();
    assertThat(column()).isEqualTo(4);
    assertThat(bench.player.location().y()).isEqualTo(Y + 4D);
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        assertThat(bench.world.blockAt(X + dx, Y + 3, Z + dz).type()).isEqualTo(TINTED_GLASS);
      }
    }
    assertThat(bench.world.blockAt(X, Y + 4, Z + 1).isAir()).isTrue();
    assertThat(bench.world.blockAt(X, Y + 4, Z - 1).type()).isEqualTo(TINTED_GLASS);
    assertThat(bench.world.blockAt(X + 1, Y + 4, Z).type()).isEqualTo(TINTED_GLASS);
  }

  @Test
  void theTopLevelLiftsEightBlocksInTheOffHandBlock() {
    learn(3);
    bench.player.inventory().setOffHand(new FakeItem(STONE, 3));
    press();
    ride(60);

    assertThat(column()).isEqualTo(8);
    assertThat(bench.world.blockAt(X, Y + 7, Z).type()).isEqualTo(STONE);
    assertThat(bench.player.inventory().offHand().amount()).isEqualTo(3);
  }

  @Test
  void theTowerStopsBelowTheFirstBlockedHeadroom() {
    learn(1);
    bench.world.set(new BlockPos(X, Y + 5, Z), FakeBlockState.of("stone"));
    press();
    ride(40);

    assertThat(column()).isEqualTo(3);
    assertThat(bench.player.location().y()).isEqualTo(Y + 3D);
  }

  @Test
  void noBlockIsPlacedInsideThePlayer() {
    learn(3);
    press();
    for (int tick = 0; tick < 60; tick++) {
      ride(1);
      double feet = bench.player.location().y();
      for (int up = 0; up < 8; up++) {
        BlockRef cell = bench.world.blockAt(X, Y + up, Z);
        if (!cell.isAir()) {
          assertThat(feet).isGreaterThanOrEqualTo(cell.y() + 1D);
        }
      }
    }
    assertThat(column()).isEqualTo(8);
  }

  @Test
  void theKeyInMidAirDoesNothing() {
    learn(3);
    bench.player.setOnGround(false);
    PlayerSwapHandItemsEvent press = press();
    bench.advance(20);

    assertThat(press.isCancelled()).isFalse();
    assertThat(column()).isZero();
  }

  @Test
  void theTowerStopsAtADeniedPlacement() {
    learn(3);
    Protector claim = Claims.refusingPlace((Loc at) -> at.blockY() >= Y + 2);
    AdaptApi.protection().register(claim);
    try {
      press();
      ride(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(column()).isEqualTo(2);
  }

  @Test
  void temporaryBlocksDropNothingAndExpireOnTime() {
    learn(1);
    press();
    ride(40);
    BlockRef broken = bench.world.blockAt(X + 1, Y + 4, Z);
    BlockBreakEvent hit = bench.breakBlock(broken);
    assertThat(hit.isCancelled() || !hit.dropItems()).isTrue();
    if (!hit.isCancelled()) {
      bench.world.set(broken.pos(), FakeBlockState.of("air"));
    }
    ride(540);
    assertThat(column()).isEqualTo(4);

    ride(80);
    assertThat(column()).isZero();
    for (int dx = -1; dx <= 1; dx++) {
      for (int dz = -1; dz <= 1; dz++) {
        assertThat(bench.world.blockAt(X + dx, Y + 3, Z + dz).type()).as("floor %d %d", dx, dz).isEqualTo(Id.minecraft("air"));
        assertThat(bench.world.blockAt(X + dx, Y + 4, Z + dz).type()).as("ring %d %d", dx, dz).isEqualTo(Id.minecraft("air"));
      }
    }
    assertThat(bench.count(TINTED_GLASS)).isZero();
  }

  @Test
  void theFoldSetsThePlayerDownAtTheBaseUnhurt() {
    learn(1);
    press();
    ride(40);
    double health = bench.player.health();
    landings.clear();
    ride(660);

    assertThat(bench.player.location().y()).isEqualTo((double) Y);
    assertThat(bench.player.isOnGround()).isTrue();
    assertThat(bench.player.fallDistance()).isZero();
    assertThat(landings).hasSizeGreaterThanOrEqualTo(4);
    assertThat(landings.stream().mapToDouble(Float::doubleValue).max().orElse(0D)).isLessThanOrEqualTo(1.5D);
    assertThat(bench.player.health()).isEqualTo(health);
  }

  @Test
  void aWalkingMobCannotClimbTheColumn() {
    learn(2);
    press();
    ride(60);

    assertThat(column()).isEqualTo(6);
    for (int up = 0; up < 6; up++) {
      BlockRef cell = bench.world.blockAt(X, Y + up, Z);
      assertThat(cell.isSolid()).isTrue();
      assertThat(TemporaryBlocks.isHeld(cell)).isTrue();
    }
    for (int dx = -2; dx <= 2; dx++) {
      for (int dz = -2; dz <= 2; dz++) {
        if (Math.abs(dx) == 2 || Math.abs(dz) == 2) {
          assertThat(bench.world.blockAt(X + dx, Y, Z + dz).isAir()).isTrue();
          assertThat(bench.world.blockAt(X + dx, Y + 1, Z + dz).isAir()).isTrue();
        }
      }
    }
  }

  @Test
  void theJournalRemovesTheBlocksAfterACrash() {
    learn(1);
    press();
    ride(40);
    List<BlockRef> tower = new ArrayList<>();
    for (int up = 0; up < 5; up++) {
      for (int dx = -1; dx <= 1; dx++) {
        for (int dz = -1; dz <= 1; dz++) {
          BlockRef cell = bench.world.blockAt(X + dx, Y + up, Z + dz);
          if (TemporaryBlocks.isHeld(cell)) {
            tower.add(cell);
          }
        }
      }
    }
    assertThat(tower).hasSize(4 + 8 + 7);
    DataKey<int[]> journal = DataKey.adapt(Watchtower.JOURNAL, DataCodecs.INT_ARRAY);
    DataKey<List<String>> states = DataKey.adapt(Watchtower.JOURNAL + "_states", DataCodecs.STRING_LIST);
    DataHolder chunk = bench.world.chunkData(0, 0);
    int[] journaled = chunk.get(journal);
    List<String> originals = chunk.get(states);
    assertThat(journaled).isNotNull();

    bench.restart();
    for (BlockRef cell : tower) {
      bench.world.set(cell.pos(), FakeBlockState.of("tinted_glass"));
    }
    chunk = bench.world.chunkData(0, 0);
    chunk.set(journal, journaled);
    if (originals != null) {
      chunk.set(states, originals);
    }
    bench.adapt.post(new ChunkEvent(bench.world, new ChunkPos(0, 0), ChunkEvent.Phase.LOAD, false));
    bench.advance(2);

    assertThat(bench.placed(TINTED_GLASS, tower)).isZero();
  }

  @Test
  void theCooldownHoldsASecondTower() {
    learn(1);
    press();
    ride(40);
    bench.player.moveTo(new Loc(bench.world, 3.5D, Y, 3.5D, 0F, 0F));
    bench.player.setOnGround(true);
    press();
    ride(40);

    assertThat(bench.world.blockAt(3, Y, 3).isAir()).isTrue();
    assertThat(bench.ready(bench.handler("ranged", "architect", AbilitySlot.THIRD, Watchtower.class))).isFalse();
  }

  private void learn(int level) {
    bench.ability("ranged", "architect", AbilitySlot.THIRD, level);
  }

  private PlayerSwapHandItemsEvent press() {
    return bench.adapt.post(new PlayerSwapHandItemsEvent(bench.player, bench.player.inventory().offHand(),
        bench.player.inventory().mainHand()));
  }

  /** Column blocks standing from the ground at the base. */
  private int column() {
    int height = 0;
    while (!bench.world.blockAt(X, Y + height, Z).isAir()) {
      height++;
    }
    return height;
  }

  /** Advances {@code ticks}, moving the player by its vertical velocity under gravity and landing on the blocks below. */
  private void ride(int ticks) {
    for (int tick = 0; tick < ticks; tick++) {
      bench.advance(1);
      Loc at = bench.player.location();
      double vy = bench.player.velocity().y();
      double floor = floor(at);
      double y = at.y() + vy;
      if (y <= floor) {
        if (at.y() > floor) {
          bench.player.setFallDistance(bench.player.fallDistance() + (float) (at.y() - floor));
        }
        landings.add(bench.player.fallDistance());
        bench.player.setFallDistance(0F);
        y = floor;
        vy = 0D;
        bench.player.setOnGround(true);
      } else {
        if (vy < 0D) {
          bench.player.setFallDistance(bench.player.fallDistance() - (float) vy);
        }
        vy = (vy - GRAVITY) * DRAG;
        bench.player.setOnGround(false);
      }
      bench.player.moveTo(at.withY(y));
      bench.player.setVelocity(new Vec3(0D, vy, 0D));
    }
  }

  /** The top of the highest solid block at or below the feet. */
  private double floor(Loc at) {
    for (int y = (int) Math.floor(at.y() + 1.0E-6D); y > Y - 4; y--) {
      if (bench.world.blockAt(at.blockX(), y - 1, at.blockZ()).isSolid()) {
        return y;
      }
    }
    return Y - 4;
  }
}
