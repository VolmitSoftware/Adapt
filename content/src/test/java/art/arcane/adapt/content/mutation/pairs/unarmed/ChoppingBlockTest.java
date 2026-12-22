package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.axe.upgraded.Worldsplitter;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.testkit.FakeBlockState;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakePlayer;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Axes, third ability: Chopping Block splits the ground along a throw and fully shreds the line. */
class ChoppingBlockTest {
  private static final Vec3 FORWARD = new Vec3(0D, 0D, 0.6D);

  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private UnarmedCueSpy cues;
  private SunderingCleave cleave;
  private FakeLiving thrown;
  private FakeLiving inLine;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillAxes.class));
    moves = new UnarmedMoves(bench);
    cues = new UnarmedCueSpy();
    bench.player.holding(FakeItem.empty());
    thrown = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
    inLine = standing(0.8D, 8D);
  }

  @AfterEach
  void stop() {
    cues.close();
    moves.close();
    bench.close();
  }

  /** Creatures stand beyond Seismic Throw's own landing wave (5.25 blocks at its third level), so only the crack reaches them. */
  private FakeLiving standing(double x, double z) {
    FakeLiving zombie = MutationKit.zombie(bench.world, x, SignatureBench.Y, z);
    zombie.setOnGround(true);
    return zombie;
  }

  private ChoppingBlock learn(int level) {
    bench.ability("unarmed", "axes", AbilitySlot.THIRD, level);
    cleave = bench.upgrade("axes", SunderingCleave.class, 1);
    return bench.handler("unarmed", "axes", AbilitySlot.THIRD, ChoppingBlock.class);
  }

  private void throwAndLand() {
    moves.hurl(thrown);
    moves.fly(thrown, FORWARD.withY(0.4D), false);
    moves.fly(thrown, FORWARD.withY(-0.2D), true);
  }

  private int full() {
    return cleave.getMaxStacks(cleave.getActiveLevel(bench.player));
  }

  @Test
  void creaturesOnTheCrackAreCutLiftedAndFullyShreddedAtTheFirstLevel() {
    learn(1);

    throwAndLand();

    assertThat(inLine.damageTaken()).isCloseTo(6D, within(1.0E-9D));
    assertThat(inLine.velocity().y()).isGreaterThanOrEqualTo(0.6D);
    assertThat(cleave.stacks(bench.player, inLine)).isEqualTo(full());
    assertThat(cues.sent("chopping_block")).isTrue();
  }

  @Test
  void theThrownCreatureIsFullyShreddedButNotCut() {
    learn(1);

    throwAndLand();

    assertThat(cleave.stacks(bench.player, thrown)).isEqualTo(full());
    assertThat(thrown.damageTaken()).isLessThan(6D);
  }

  @Test
  void theTopLevelCrackRunsTenBlocksAndCutsForTen() {
    learn(3);
    FakeLiving far = standing(0.5D, 11.5D);

    throwAndLand();

    assertThat(far.damageTaken()).isCloseTo(10D, within(1.0E-9D));
    assertThat(inLine.damageTaken()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void onlyTheLineAheadOfTheLandingIsCut() {
    learn(1);
    FakeLiving beside = standing(3.5D, 8D);
    FakeLiving beyond = standing(0.5D, 10D);
    FakeLiving behind = standing(0.5D, -3.5D);
    FakeLiving jumping = MutationKit.zombie(bench.world, 0.2D, SignatureBench.Y, 8.3D);
    jumping.setOnGround(false);

    throwAndLand();

    assertThat(beside.damageTaken()).isZero();
    assertThat(beyond.damageTaken()).isZero();
    assertThat(behind.damageTaken()).isZero();
    assertThat(jumping.damageTaken()).isZero();
  }

  @Test
  void nothingCracksBeforeTheLanding() {
    learn(3);

    moves.hurl(thrown);
    moves.fly(thrown, FORWARD.withY(0.4D), false);
    moves.fly(thrown, FORWARD.withY(0.1D), false);

    assertThat(inLine.damageTaken()).isZero();
    assertThat(cues.sent("chopping_block")).isFalse();
  }

  @Test
  void punchesHitAFullyShreddedCreatureFifteenPercentHarder() {
    learn(1);
    throwAndLand();

    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, inLine, 10D, false);

    assertThat(hit.damage()).isCloseTo(11.5D, within(1.0E-9D));
  }

  @Test
  void playersOnTheCrackTakeTwoStacksAndNoPunchBonus() {
    learn(1);
    FakePlayer rival = bench.platform.player("Rival", 0.4D, SignatureBench.Y, 8.4D);
    rival.setOnGround(true);

    throwAndLand();

    assertThat(cleave.stacks(bench.player, rival)).isEqualTo(2);
    assertThat(bench.kit.hit(bench.player, rival, 10D, false).damage()).isCloseTo(10D, within(1.0E-9D));
  }

  @Test
  void worldsplitterMultipliesTheCut() {
    learn(1);
    Worldsplitter splitter = bench.upgrade("axes", Worldsplitter.class, 2);

    throwAndLand();

    assertThat(inLine.damageTaken()).isCloseTo(6D * Math.max(1D, splitter.getDamageMultiplier(2)), within(1.0E-9D));
  }

  @Test
  void theCrackChangesNoBlocks() {
    learn(3);
    for (int z = 2; z <= 13; z++) {
      bench.world.set(new BlockPos(0, SignatureBench.Y - 1, z), FakeBlockState.of("grass_block"));
    }

    throwAndLand();

    for (int z = 2; z <= 13; z++) {
      assertThat(bench.world.blockAt(0, SignatureBench.Y - 1, z).type()).isEqualTo(Id.minecraft("grass_block"));
    }
  }

  @Test
  void yourOwnPetOnTheCrackIsSpared() {
    learn(1);
    inLine.setTameOwner(bench.player.uuid());

    throwAndLand();

    assertThat(inLine.damageTaken()).isZero();
  }
}
