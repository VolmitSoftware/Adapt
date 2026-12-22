package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.TestCores;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.AdaptClock;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.protection.Protector;
import art.arcane.adapt.content.adaptation.architect.upgraded.WreckingHand;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Architect leading Chronos, second ability: Echo Mason records your placements and replays them paid. */
class EchoMasonTest {
  private static final int Y = SignatureBench.Y;
  private static final Id STONE = Id.minecraft("stone");
  private static final Id DIRT = Id.minecraft("dirt");
  private static final int FLOOR = Y - 1;

  @TempDir
  Path data;

  private ArchitectRig rig;
  private Clock clock;

  @BeforeEach
  void start() {
    rig = new ArchitectRig(data, "chronos", SkillChronos.class);
    clock = new Clock(System.currentTimeMillis());
    TestCores.setField(rig.bench.adapt.core(), "systemClock", clock);
    for (int x = -12; x <= 12; x++) {
      for (int z = -12; z <= 12; z++) {
        rig.block(x, FLOOR, z, "stone");
      }
    }
  }

  @AfterEach
  void stop() {
    rig.close();
  }

  private EchoMason learn(int level) {
    return rig.learn(AbilitySlot.SECOND, level, EchoMason.class);
  }

  private void face(float yaw, float pitch) {
    Loc at = rig.bench.player.location();
    rig.bench.player.moveTo(new Loc(at.world(), at.x(), at.y(), at.z(), yaw, pitch));
  }

  /** Sneak and swap hands with the clock, aimed at {@code target} or at nothing. */
  private PlayerSwapHandItemsEvent gesture(@Nullable BlockRef target) {
    rig.bench.player.setLastTwoTargetBlocks(target == null ? List.of()
        : List.of(rig.bench.world.blockAt(target.x(), target.y() + 1, target.z()), target));
    rig.bench.player.setSneaking(true);
    rig.bench.player.holding(new FakeItem(Id.minecraft("clock"), 1));
    PlayerSwapHandItemsEvent swap = rig.bench.adapt.post(new PlayerSwapHandItemsEvent(rig.bench.player,
        rig.bench.player.inventory().mainHand(), rig.bench.player.inventory().offHand()));
    rig.bench.player.setSneaking(false);
    return swap;
  }

  /** Records {@code types} placed one a second along {@code dx, dz} from the spot at x, z. */
  private void record(int x, int z, int dx, int dz, Id... types) {
    gesture(null);
    for (int index = 0; index < types.length; index++) {
      rig.place(x + dx * index, Y, z + dz * index, types[index].path());
      clock.advance(1_000L);
    }
    gesture(null);
  }

  private void supply(Id type, int amount) {
    rig.bench.player.inventory().setItem(5, new FakeItem(type, amount));
  }

  private BlockRef at(int x, int y, int z) {
    return rig.bench.world.blockAt(x, y, z);
  }

  @Test
  void theGestureRecordsAndARecordingKeepsPlacementsUpToTheCap() {
    EchoMason echo = learn(1);
    echo.getConfig().placementsByLevel = new int[]{2, 3, 3};
    assertThat(gesture(null).isCancelled()).isTrue();
    for (int x = 0; x < 4; x++) {
      rig.place(x, Y, -6, "stone");
    }
    gesture(null);
    supply(STONE, 10);

    gesture(at(0, FLOOR, 6));
    rig.bench.advance(40);

    assertThat(rig.bench.placed(STONE, List.of(at(-1, Y, 6), at(0, Y, 6), at(1, Y, 6), at(2, Y, 6)))).isEqualTo(2);
  }

  @Test
  void aHigherLevelRecordsMore() {
    EchoMason echo = learn(2);
    echo.getConfig().placementsByLevel = new int[]{2, 3, 3};
    record(0, -6, 1, 0, STONE, STONE, STONE, STONE);
    supply(STONE, 10);

    gesture(at(0, FLOOR, 6));
    rig.bench.advance(40);

    assertThat(rig.bench.placed(STONE, List.of(at(-1, Y, 6), at(0, Y, 6), at(1, Y, 6), at(2, Y, 6)))).isEqualTo(3);
  }

  @Test
  void aReplayLaysInRecordedOrderTurnedToTheFacing() {
    learn(1);
    face(0F, 0F);
    record(0, -6, 0, 1, STONE, DIRT);
    supply(STONE, 4);
    rig.bench.player.inventory().setItem(6, new FakeItem(DIRT, 4));
    face(90F, 0F);

    gesture(at(5, FLOOR, 5));
    rig.bench.advance(1);
    assertThat(at(5, Y, 5).type()).isEqualTo(STONE);
    assertThat(at(4, Y, 5).isAir()).isTrue();
    rig.bench.advance(20);

    assertThat(at(4, Y, 5).type()).isEqualTo(DIRT);
  }

  @Test
  void aReplayLookingStraightDownIsMirrored() {
    learn(1);
    face(0F, 0F);
    record(0, -6, 1, 0, STONE, DIRT);
    supply(STONE, 4);
    rig.bench.player.inventory().setItem(6, new FakeItem(DIRT, 4));

    face(0F, 90F);
    gesture(at(5, FLOOR, 5));
    rig.bench.advance(40);

    assertThat(at(5, Y, 5).type()).isEqualTo(STONE);
    assertThat(at(4, Y, 5).type()).isEqualTo(DIRT);
  }

  @Test
  void everyBlockIsPaidAndAMissingBlockStopsAndReports() {
    learn(1);
    record(0, -6, 1, 0, STONE, STONE, STONE);
    supply(STONE, 2);

    gesture(at(5, FLOOR, 5));
    rig.bench.advance(60);

    assertThat(rig.bench.placed(STONE, List.of(at(4, Y, 5), at(5, Y, 5), at(6, Y, 5)))).isEqualTo(2);
    assertThat(rig.bench.count(STONE)).isZero();
    assertThat(rig.bench.player.actionBars()).anyMatch((String line) -> line.contains("stone") || line.contains("missing"));
  }

  @Test
  void storedSecondsRushTheReplayAtOnePerSixteenBlocks() {
    learn(1);
    record(0, -6, 1, 0, STONE, STONE, STONE);
    supply(STONE, 3);
    rig.bench.player.inventory().setItem(7, ChronoTimeBottle.withStoredSeconds(10D));

    gesture(at(5, FLOOR, 5));
    rig.bench.advance(1);

    assertThat(rig.bench.placed(STONE, List.of(at(4, Y, 5), at(5, Y, 5), at(6, Y, 5)))).isEqualTo(3);
    assertThat(ChronoTimeBottle.getStoredSeconds(rig.bench.player.inventory().item(7))).isCloseTo(9D, within(1.0E-6D));
  }

  @Test
  void aDoorIsLaidWholeOrNotAtAll() {
    learn(1);
    gesture(null);
    rig.bench.world.set(new BlockPos(0, Y, -6), new FakeBlockState(Id.minecraft("oak_door"),
        Map.of("half", "lower", "facing", "north")));
    rig.bench.adapt.post(new art.arcane.adapt.platform.event.block.BlockPlaceEvent(rig.bench.player, at(0, Y, -6),
        FakeBlockState.of("air"), at(0, FLOOR, -6), FakeItem.of("oak_door"), art.arcane.adapt.platform.entity.Hand.MAIN_HAND));
    gesture(null);
    supply(Id.minecraft("oak_door"), 2);

    gesture(at(5, FLOOR, 5));
    rig.bench.advance(20);
    assertThat(at(5, Y, 5).type()).isEqualTo(Id.minecraft("oak_door"));
    assertThat(at(5, Y + 1, 5).state().property("half")).isEqualTo("upper");

    rig.block(-5, Y + 1, 5, "stone");
    gesture(at(-5, FLOOR, 5));
    rig.bench.advance(20);
    assertThat(at(-5, Y, 5).isAir()).isTrue();
    assertThat(rig.bench.count(Id.minecraft("oak_door"))).isOne();
  }

  @Test
  void aCellAcrossAClaimIsRefusedAndTheRestIsLaid() {
    learn(1);
    record(0, -6, 1, 0, STONE, STONE, STONE);
    supply(STONE, 3);
    Protector claim = new ClaimEastOf(6D);
    AdaptApi.protection().register(claim);
    try {
      gesture(at(5, FLOOR, 5));
      rig.bench.advance(60);
    } finally {
      AdaptApi.protection().unregister(claim);
    }

    assertThat(at(4, Y, 5).type()).isEqualTo(STONE);
    assertThat(at(5, Y, 5).type()).isEqualTo(STONE);
    assertThat(at(6, Y, 5).isAir()).isTrue();
  }

  @Test
  void erasingOneReplayedBlockErasesTheReplayAndRefundsIt() {
    learn(1);
    rig.bench.upgrade("architect", WreckingHand.class, 3);
    record(0, -6, 1, 0, STONE, STONE, STONE);
    supply(STONE, 3);
    gesture(at(5, FLOOR, 5));
    rig.bench.advance(60);
    assertThat(rig.bench.count(STONE)).isZero();

    rig.bench.adapt.post(new BlockBreakEvent(rig.bench.player, at(5, Y, 5), true, 0));

    assertThat(at(4, Y, 5).isAir()).isTrue();
    assertThat(at(6, Y, 5).isAir()).isTrue();
    assertThat(rig.bench.count(STONE)).isEqualTo(2);
  }

  @Test
  void withoutAClockTheGestureDoesNothing() {
    learn(3);
    rig.bench.player.setSneaking(true);
    rig.bench.player.holding(FakeItem.empty());

    PlayerSwapHandItemsEvent swap = rig.bench.adapt.post(new PlayerSwapHandItemsEvent(rig.bench.player,
        rig.bench.player.inventory().mainHand(), rig.bench.player.inventory().offHand()));

    assertThat(swap.isCancelled()).isFalse();
  }

  /** Refuses every check from {@code fromX} east, as a claim there would. */
  private static final class ClaimEastOf implements Protector {
    private final double fromX;

    private ClaimEastOf(double fromX) {
      this.fromX = fromX;
    }

    @Override
    public String name() {
      return "claim-east";
    }

    @Override
    public boolean enabledByDefault() {
      return true;
    }

    @Override
    public boolean allows(ProtectionCheck check, PlayerRef player, Loc location, @Nullable EntityRef victim,
                          @Nullable Id adaptation) {
      return location == null || location.x() < fromX;
    }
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
}
