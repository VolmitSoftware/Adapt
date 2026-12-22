package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.mutation.pairs.PairCooldowns;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.ChunkPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Architect, first ability: Redoubt builds a curved parapet from carried blocks on the swap key. */
class RedoubtTest {
  private static final Id STONE = Id.minecraft("stone");
  private static final int Y = SignatureBench.Y;

  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "architect", SkillArchitect.class);
    for (int x = -12; x <= 12; x++) {
      for (int z = -4; z <= 16; z++) {
        shield.bench.world.set(x, Y - 1, z, "dirt");
      }
    }
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void swapWhileBlockingBuildsAParapetWithASlitAndCancelsTheSwap() {
    Redoubt redoubt = learn(1);
    carry(64);

    PlayerSwapHandItemsEvent swap = swap();
    shield.bench.advance(8);

    assertThat(swap.isCancelled()).isTrue();
    assertThat(arc(0, 8)).isEqualTo(9);
    assertThat(block(0, Y, 2).type()).isEqualTo(STONE);
    assertThat(block(0, Y + 1, 2).isAir()).isTrue();
    assertThat(carried()).isEqualTo(55);
    assertThat(shield.bench.ready(redoubt)).isFalse();
  }

  @Test
  void swapWithoutBlockingSwapsNormally() {
    learn(1);
    carry(64);
    shield.shield();
    shield.bench.player.setBlocking(false);

    PlayerSwapHandItemsEvent swap = shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), shield.bench.player.inventory().mainHand()));
    shield.bench.advance(8);

    assertThat(swap.isCancelled()).isFalse();
    assertThat(arc(0, 8)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void carryingNoBlocksBuildsNothingAndStartsNoCooldown() {
    Redoubt redoubt = learn(1);
    shield.shield();
    shield.bench.player.setBlocking(true);

    swap();
    shield.bench.advance(8);

    assertThat(arc(0, 8)).isZero();
    assertThat(shield.bench.ready(redoubt)).isTrue();
  }

  @Test
  void theTopLevelBuildsAWiderParapet() {
    learn(3);
    carry(64);

    swap();
    shield.bench.advance(8);

    assertThat(arc(0, 8)).isEqualTo(17);
    assertThat(carried()).isEqualTo(64 - 17);
  }

  @Test
  void aSpotAMobStandsInIsLeftOpen() {
    learn(1);
    carry(64);
    shield.zombie(1.5D, 2.5D);

    swap();
    shield.bench.advance(8);

    assertThat(block(1, Y, 2).isAir()).isTrue();
    assertThat(block(1, Y + 1, 2).isAir()).isTrue();
    assertThat(arc(0, 8)).isEqualTo(7);
    assertThat(carried()).isEqualTo(64 - 7);
  }

  @Test
  void spotsThePlayerMayNotBuildOnAreSkipped() {
    learn(1);
    carry(64);
    Protector claim = new Claim(2D);
    AdaptApi.protection().register(claim);
    try {
      swap();
      shield.bench.advance(8);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(block(0, Y, 2).isAir()).isTrue();
    assertThat(block(2, Y, 1).type()).isEqualTo(STONE);
    assertThat(arc(0, 8)).isEqualTo(4);
    assertThat(carried()).isEqualTo(64 - 4);
  }

  @Test
  void aSecondSwapNearTheParapetFoldsItBackExactly() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);

    PlayerSwapHandItemsEvent again = swap();
    shield.bench.advance(2);

    assertThat(again.isCancelled()).isTrue();
    assertThat(arc(0, 8)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aSwapFarFromTheParapetFoldsItAndRaisesANewOne() {
    Redoubt redoubt = learn(1);
    PairCooldowns.set(redoubt, 0L);
    carry(64);
    swap();
    shield.bench.advance(8);
    moveTo(0.5D, 9.5D);

    swap();
    shield.bench.advance(8);

    assertThat(arc(0, 8)).isZero();
    assertThat(arc(9, 16)).isEqualTo(9);
    assertThat(carried()).isEqualTo(64 - 9);
  }

  @Test
  void aParapetFoldsWhenItsTimeIsUp() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);

    shield.bench.advance(2_410);

    assertThat(arc(0, 8)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void walkingTwentyBlocksAwayFoldsIt() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);

    moveTo(0.5D, 24.5D);
    shield.bench.advance(10);

    assertThat(arc(0, 8)).isZero();
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aBlockAPlayerBreaksDropsNothingAndIsLostToTheOwner() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);
    BlockRef broken = block(0, Y, 2);

    BlockBreakEvent mined = shield.bench.breakBlock(broken);
    shield.bench.advance(2);

    assertThat(mined.isCancelled()).isFalse();
    assertThat(shield.bench.world.items()).isEmpty();
    swap();
    shield.bench.advance(2);
    assertThat(carried()).isEqualTo(64 - 1);
  }

  @Test
  void aCreeperBlastCannotTakeABlockOutOfIt() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);
    List<BlockRef> cells = new ArrayList<>();
    for (int x = -2; x <= 2; x++) {
      for (int y = Y; y <= Y + 1; y++) {
        cells.add(block(x, y, 2));
      }
    }
    EntityRef creeper = shield.bench.world.spawn(Id.minecraft("creeper"),
        new Loc(shield.bench.world, 0.5D, Y, 5.5D, 0F, 0F), (EntityRef prepared) -> {
        });

    EntityExplodeEvent blast = shield.bench.adapt.post(new EntityExplodeEvent(creeper, creeper.location(), cells, 1F));

    assertThat(blast.blocks().stream().filter((BlockRef cell) -> !cell.isAir())).isEmpty();
  }

  @Test
  void blocksLeftStandingByACrashAreClearedOnChunkLoadAndPaidBackOnce() throws ReflectiveOperationException {
    Redoubt redoubt = learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);
    assertThat(carried()).isEqualTo(55);

    crash(redoubt);
    for (int chunkX = -1; chunkX <= 0; chunkX++) {
      shield.bench.adapt.post(new ChunkEvent(shield.bench.world, new ChunkPos(chunkX, 0), ChunkEvent.Phase.LOAD, false));
    }
    shield.bench.advance(2);
    assertThat(arc(0, 8)).isZero();
    assertThat(carried()).isEqualTo(55);

    shield.bench.adapt.post(new PlayerJoinEvent(shield.bench.player));
    shield.bench.advance(2);
    assertThat(carried()).isEqualTo(64);

    shield.bench.adapt.post(new PlayerJoinEvent(shield.bench.player));
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void quittingFoldsItAndTheBlocksCameBackWhenTheOwnerJoinsAgain() {
    learn(1);
    carry(64);
    swap();
    shield.bench.advance(8);

    shield.bench.adapt.post(new PlayerQuitEvent(shield.bench.player));
    shield.bench.advance(2);
    assertThat(arc(0, 8)).isZero();

    shield.bench.adapt.post(new PlayerJoinEvent(shield.bench.player));
    assertThat(carried()).isEqualTo(64);
  }

  @Test
  void aBuildTakesTheBlockCarriedMostOf() {
    learn(1);
    shield.bench.player.inventory().addItem(new FakeItem(Id.minecraft("oak_planks"), 20));
    shield.bench.player.inventory().addItem(new FakeItem(STONE, 40));

    swap();
    shield.bench.advance(8);

    assertThat(block(0, Y, 2).type()).isEqualTo(STONE);
  }

  private Redoubt learn(int level) {
    return shield.ability(AbilitySlot.FIRST, level, Redoubt.class);
  }

  private void carry(int stone) {
    shield.bench.player.inventory().addItem(new FakeItem(STONE, stone));
  }

  private int carried() {
    int total = 0;
    for (ItemRef stack : shield.bench.player.inventory().contents()) {
      total += stack.type().equals(STONE) ? stack.amount() : 0;
    }
    return total;
  }

  private PlayerSwapHandItemsEvent swap() {
    shield.shield();
    shield.bench.player.setBlocking(true);
    return shield.bench.adapt.post(new PlayerSwapHandItemsEvent(shield.bench.player,
        shield.bench.player.inventory().offHand(), shield.bench.player.inventory().mainHand()));
  }

  private BlockRef block(int x, int y, int z) {
    return shield.bench.world.blockAt(x, y, z);
  }

  /** Stone standing in the two rows of the parapet between {@code fromZ} and {@code toZ}. */
  private int arc(int fromZ, int toZ) {
    int count = 0;
    for (int x = -6; x <= 6; x++) {
      for (int y = Y; y <= Y + 2; y++) {
        for (int z = fromZ; z <= toZ; z++) {
          count += block(x, y, z).type().equals(STONE) ? 1 : 0;
        }
      }
    }
    return count;
  }

  private void moveTo(double x, double z) {
    shield.bench.player.teleport(new Loc(shield.bench.world, x, Y, z, 0F, 0F), TeleportCause.PLUGIN);
  }

  /** Forgets the ability's in-memory state without restoring a block, as a crash does. */
  private static void crash(Redoubt redoubt) throws ReflectiveOperationException {
    Field standing = Redoubt.class.getDeclaredField("stands");
    standing.setAccessible(true);
    ((Map<?, ?>) standing.get(redoubt)).clear();
    Field terrain = Redoubt.class.getDeclaredField("terrain");
    terrain.setAccessible(true);
    Object held = terrain.get(redoubt);
    for (String name : List.of("cells", "leases")) {
      Field field = held.getClass().getDeclaredField(name);
      field.setAccessible(true);
      ((Map<?, ?>) field.get(held)).clear();
    }
  }

  /** Land at or past {@code edge} along z that the player may not build on. */
  private static final class Claim implements Protector {
    private final double edge;

    private Claim(double edge) {
      this.edge = edge;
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
      return check != ProtectionCheck.BLOCK_PLACE || location == null || location.z() < edge;
    }
  }
}
