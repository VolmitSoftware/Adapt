package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Rift leading Architect, first ability: Sky Footing lays a glass floor under an arrival in open air. */
class SkyFootingTest {
  private static final Id GLASS = Id.minecraft("tinted_glass");
  private static final Id CRACKED = Id.minecraft("white_stained_glass");
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");
  private static final int FLOOR_Y = SignatureBench.Y - 1;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillRift.class, SkillArchitect.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aBlinkIntoOpenAirLaysAThreeByThreeFloorAtTheFirstLevel() {
    learn(1);

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(floor(40, 1)).isEqualTo(9);
    assertThat(bench.world.blockAt(42, FLOOR_Y, 0).type().isAir()).isTrue();
  }

  @Test
  void theTopLevelLaysAFiveByFiveFloorAndAPearlLandingCounts() {
    learn(3);

    RiftArrivalMoves.pearl(bench, RiftArrivalMoves.far(bench));

    assertThat(floor(40, 2)).isEqualTo(25);
  }

  @Test
  void groundWithinFiveBlocksBelowMeansNoFloorAndSixBelowStillLaysOne() {
    learn(1);
    bench.world.set(40, SignatureBench.Y - 5, 0, "stone");
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    assertThat(floor(40, 1)).as("stone five below").isZero();

    bench.world.set(60, SignatureBench.Y - 6, 0, "stone");
    RiftArrivalMoves.blink(bench, new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    assertThat(floor(60, 1)).as("stone six below").isEqualTo(9);
  }

  @Test
  void theFloorHoldsPastItsTimeWhileYouStandOnIt() {
    learn(1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    bench.advance(800);

    assertThat(floor(40, 1)).isEqualTo(9);
  }

  @Test
  void stepOffAndTheTimerStartsAfterTheGraceThenTheGlassCracksBeforeItGoes() {
    learn(1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    bench.player.moveTo(new Loc(bench.world, 43.5D, SignatureBench.Y, 0.5D));

    bench.advance(440);
    assertThat(floor(40, 1)).as("grace plus hold not over").isEqualTo(9);

    bench.advance(30);
    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type()).as("warning").isEqualTo(CRACKED);

    bench.advance(60);
    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type().isAir()).as("gone").isTrue();
    assertThat(bench.world.blockAt(39, FLOOR_Y, -1).type().isAir()).isTrue();
  }

  @Test
  void blocksBuiltOffTheFloorHoldItAndStayWhenItGoes() {
    learn(1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    place(42, 41);
    place(43, 42);
    bench.player.moveTo(new Loc(bench.world, 43.5D, SignatureBench.Y, 0.5D));

    bench.advance(800);
    assertThat(floor(40, 1)).as("standing on the bridge").isEqualTo(9);

    bench.player.moveTo(new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));
    bench.advance(500);
    assertThat(floor(40, 1)).as("floor gone").isZero();
    assertThat(bench.world.blockAt(42, FLOOR_Y, 0).type()).isEqualTo(Id.minecraft("stone"));
    assertThat(bench.world.blockAt(43, FLOOR_Y, 0).type()).isEqualTo(Id.minecraft("stone"));
  }

  @Test
  void loggingOutOnTheFloorRemovesItAndTheNextLoginGivesSlowFalling() {
    learn(1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    bench.adapt.post(new PlayerQuitEvent(bench.player));
    bench.advance(1);
    assertThat(floor(40, 1)).isZero();

    bench.adapt.post(new PlayerJoinEvent(bench.player));
    assertThat(bench.player.hasEffect(SLOW_FALLING)).isTrue();
    assertThat(bench.player.effect(SLOW_FALLING).durationTicks()).isEqualTo(200);
  }

  @Test
  void aNewFloorReplacesTheOldOneOnceYouHaveLeftIt() {
    learn(1);
    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    bench.player.moveTo(new Loc(bench.world, 50.5D, SignatureBench.Y, 0.5D));

    RiftArrivalMoves.blink(bench, new Loc(bench.world, 60.5D, SignatureBench.Y, 0.5D));

    assertThat(floor(60, 1)).isEqualTo(9);
    assertThat(floor(40, 1)).isZero();
  }

  @Test
  void glassGoesOnlyWhereTheClaimLetsYouBuild() {
    learn(1);
    try (ClaimPast ignored = ClaimPast.open(40D, ProtectionCheck.BLOCK_PLACE)) {
      RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));
    }

    assertThat(bench.world.blockAt(40, FLOOR_Y, 0).type()).isEqualTo(GLASS);
    assertThat(bench.world.blockAt(41, FLOOR_Y, 0).type().isAir()).isTrue();
    assertThat(floor(40, 1)).isEqualTo(6);
  }

  @Test
  void withoutTheAbilityNoFloor() {
    bench.kit.mutate("rift", "architect");

    RiftArrivalMoves.blink(bench, RiftArrivalMoves.far(bench));

    assertThat(floor(40, 1)).isZero();
  }

  private void learn(int level) {
    bench.ability("rift", "architect", AbilitySlot.FIRST, level);
    assertThat(bench.handler("rift", "architect", AbilitySlot.FIRST, SkyFooting.class)).isNotNull();
  }

  private int floor(int x, int half) {
    int glass = 0;
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        glass += GLASS.equals(bench.world.blockAt(x + dx, FLOOR_Y, dz).type()) ? 1 : 0;
      }
    }
    return glass;
  }

  private void place(int x, int againstX) {
    BlockRef block = bench.world.blockAt(x, FLOOR_Y, 0);
    BlockStateRef replaced = block.state();
    bench.world.set(x, FLOOR_Y, 0, "stone");
    bench.adapt.post(new BlockPlaceEvent(bench.player, block, replaced, bench.world.blockAt(againstX, FLOOR_Y, 0),
        FakeItem.of("stone"), Hand.MAIN_HAND));
  }
}
