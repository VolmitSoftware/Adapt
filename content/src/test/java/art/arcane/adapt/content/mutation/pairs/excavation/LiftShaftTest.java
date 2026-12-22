package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.architect.ArchitectElevator;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.content.skill.SkillExcavation;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Excavation leading Architect, second ability: Lift Shaft carries a sunk shaft through stone, lines it and links its ends. */
class LiftShaftTest {
  private static final Id COBBLE = Id.minecraft("cobblestone");
  private static final Id STONE = Id.minecraft("stone");

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillExcavation.class, SkillArchitect.class));
    for (int x = -2; x <= 2; x++) {
      for (int z = -2; z <= 2; z++) {
        for (int y = 0; y <= 54; y++) {
          bench.world.set(x, y, z, "stone");
        }
      }
    }
    Ground.column(bench, 0, 0, 60, 55, "dirt");
    bench.world.set(1, 58, 0, "sand").set(-1, 57, 0, "gravel").set(0, 56, 1, "water");
    bench.world.set(1, 50, 0, "air").set(0, 48, -1, "lava");
    bench.player.holding(Ground.shovel());
    bench.player.inventory().setItem(3, FakeItem.tool("iron_pickaxe", 5000));
    bench.player.inventory().setOffHand(new FakeItem(COBBLE, 64));
    bench.player.inventory().setItem(9, new FakeItem(COBBLE, 64));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  private LiftShaft learn(int level) {
    Ground.setUp(bench, "architect", AbilitySlot.SECOND, level, Map.of());
    Ground.landshaper(bench);
    Ground.learn(bench, "architect", ArchitectElevator.class, 1);
    LiftShaft lift = bench.handler("excavation", "architect", AbilitySlot.SECOND, LiftShaft.class);
    lift.getConfig().durabilityPerBlock = 0;
    return lift;
  }

  private void sink() {
    Ground.sink(bench);
    bench.advance(400);
  }

  private int openBetween(int low, int high) {
    int open = 0;
    for (int y = low; y <= high; y++) {
      open += bench.world.blockAt(0, y, 0).isAir() ? 1 : 0;
    }
    return open;
  }

  /** The player digs {@code top} down to {@code bottom} at the origin with a pickaxe, then the floor stays. */
  private void digByHand(int top, int bottom) {
    for (int y = top; y >= bottom; y--) {
      BlockRef block = bench.world.set(0, y, 0, "stone").blockAt(0, y, 0);
      bench.adapt.post(new BlockBreakEvent(bench.player, block, true, 0));
      bench.world.set(0, y, 0, "air");
    }
  }

  private void clickFloor(int y) {
    Stakes.hold(bench);
    bench.player.inventory().setOffHand(new FakeItem(COBBLE, 64));
    bench.player.setSneaking(true);
    Stakes.click(bench, bench.world.blockAt(0, y, 0), BlockFace.UP);
    bench.advance(400);
  }

  @Test
  void theShaftCarriesOnThroughStoneToTheLevelDepth() {
    LiftShaft lift = learn(1);

    sink();

    assertThat(openBetween(46, 59)).isEqualTo(14);
    assertThat(bench.world.blockAt(0, 44, 0).type()).isEqualTo(STONE);
    assertThat(lift.getConfig().depthByLevel[0]).isEqualTo(16);
    assertThat(bench.count(Id.minecraft("cobblestone"))).isGreaterThan(0);
  }

  @Test
  void aHigherLevelDigsDeeper() {
    learn(2);
    for (int y = 20; y <= 54; y++) {
      bench.world.set(0, y, 0, "stone");
    }
    bench.world.set(0, 48, -1, "stone");

    sink();

    assertThat(openBetween(30, 59)).isEqualTo(30);
    assertThat(bench.world.blockAt(0, 28, 0).type()).isEqualTo(STONE);
  }

  @Test
  void wallsAreLinedOnlyWhereAirFluidSandOrGravel() {
    learn(1);

    sink();

    assertThat(bench.world.blockAt(1, 58, 0).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(-1, 57, 0).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, 56, 1).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(1, 50, 0).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, 57, 1).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(0, 52, 1).type()).isEqualTo(STONE);
  }

  @Test
  void theTopAndTheBottomAreLinkedAsAnElevatorPair() {
    learn(1);

    sink();

    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 60, 0))).isTrue();
    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 45, 0))).isTrue();
  }

  @Test
  void aShaftStopsAboveALavaPocket() {
    learn(1);
    bench.world.set(0, 52, 0, "lava");

    sink();

    assertThat(bench.world.blockAt(0, 52, 0).type()).isEqualTo(Id.minecraft("lava"));
    assertThat(bench.world.blockAt(0, 53, 0).type()).isEqualTo(STONE);
    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 54, 0))).isTrue();
  }

  @Test
  void aPickaxeDugShaftIsLinedAndLinkedFromItsFloor() {
    LiftShaft lift = learn(1);
    digByHand(60, 52);

    clickFloor(51);

    assertThat(bench.world.blockAt(1, 58, 0).type()).isEqualTo(COBBLE);
    assertThat(bench.world.blockAt(0, 56, 1).type()).isEqualTo(COBBLE);
    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 60, 0))).isTrue();
    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 52, 0))).isTrue();
    assertThat(lift.getConfig().maxExistingHeightByLevel[0]).isEqualTo(64);
  }

  @Test
  void aShaftYouDidNotDigIsRefused() {
    learn(1);
    for (int y = 60; y >= 52; y--) {
      bench.world.set(0, y, 0, "air");
    }

    clickFloor(51);

    assertThat(bench.world.blockAt(1, 58, 0).type()).isEqualTo(Id.minecraft("sand"));
    assertThat(ArchitectElevator.isElevator(bench.world.blockAt(0, 60, 0))).isFalse();
    assertThat(bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("did not dig"));
  }

  @Test
  void aDigShorterThanFourDoesNotCountAsAShaftYouDug() {
    learn(1);
    digByHand(60, 59);
    for (int y = 58; y >= 52; y--) {
      bench.world.set(0, y, 0, "air");
    }

    clickFloor(51);

    assertThat(bench.world.blockAt(1, 58, 0).type()).isEqualTo(Id.minecraft("sand"));
  }

  @Test
  void aSinkWithoutABlockInTheOffHandOnlyDigsTheSoil() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.empty());

    sink();

    assertThat(bench.world.blockAt(0, 54, 0).type()).isEqualTo(STONE);
    assertThat(bench.world.blockAt(1, 58, 0).type()).isEqualTo(Id.minecraft("sand"));
  }
}
