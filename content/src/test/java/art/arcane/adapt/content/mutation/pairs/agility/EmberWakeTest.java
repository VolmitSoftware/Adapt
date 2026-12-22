package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Nether, second ability: Ember Wake burns creatures that step into a top-speed runner's path. */
class EmberWakeTest {
  private static final int STEPS = 6;

  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillNether.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aPursuerSteppingOnThePathTakesFireDamageAndBurns() {
    learn(1);
    AgilityParents.topSpeed(bench);
    run();
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    bench.advance(5);

    assertThat(zombie.health()).isCloseTo(18D, within(1.0E-9D));
    assertThat(zombie.fireTicks()).isPositive();
  }

  @Test
  void theTopLevelBurnsHarderAndEachCreatureOnlyOnceEveryTwoSeconds() {
    learn(3);
    AgilityParents.topSpeed(bench);
    run();
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    bench.advance(5);
    double once = zombie.health();
    bench.advance(20);

    assertThat(once).isCloseTo(16D, within(1.0E-9D));
    assertThat(zombie.health()).isCloseTo(16D, within(1.0E-9D));
  }

  @Test
  void thePathPlacesNoFireBlock() {
    learn(3);
    AgilityParents.topSpeed(bench);
    run();
    bench.advance(10);

    for (int z = 0; z <= STEPS; z++) {
      assertThat(bench.world.blockAt(0, SignatureBench.Y, z).type()).isNotEqualTo(Id.minecraft("fire"));
      assertThat(bench.world.blockAt(0, SignatureBench.Y, z).type()).isNotEqualTo(Id.minecraft("soul_fire"));
    }
  }

  @Test
  void aFireImmuneMobIsUnaffected() {
    learn(3);
    AgilityParents.topSpeed(bench);
    run();
    AgilityMob blaze = AgilityMob.at(bench, "blaze", 0.5D, 2.5D);
    blaze.setFireImmune(true);

    bench.advance(5);

    assertThat(blaze.health()).isEqualTo(20D);
  }

  @Test
  void thePathExpiresAfterTheLevelTime() {
    learn(1);
    AgilityParents.topSpeed(bench);
    run();
    bench.advance(45);
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    bench.advance(10);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aSlowRunLeavesNoPath() {
    learn(3);
    run();
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    bench.advance(10);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  /** Sprints along z from the start, one block per move. */
  private void run() {
    bench.player.setSprinting(true);
    bench.player.setOnGround(true);
    for (int step = 0; step < STEPS; step++) {
      Loc from = bench.player.location();
      Loc to = from.add(0D, 0D, 1D);
      bench.player.moveTo(to);
      bench.adapt.post(new PlayerMoveEvent(bench.player, from, to));
    }
  }

  private void learn(int level) {
    bench.ability("agility", "nether", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Slipstream.class, 1);
  }
}
