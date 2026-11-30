package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillArchitect;
import art.arcane.adapt.platform.value.Loc;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Architect, second ability: Chalked Trail leaves chalk marks along the blood trail. */
class ChalkedTrailTest {
  @TempDir
  Path data;

  private HunterBench hunter;
  private ChalkedTrail chalk;
  private StalkersTrail trail;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "architect", SkillArchitect.class);
    hunter.learn(AbilitySlot.SECOND, 1);
    chalk = hunter.bench.handler("hunter", "architect", AbilitySlot.SECOND, ChalkedTrail.class);
    trail = hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aTrailedMobLeavesAMark() {
    trail.wounds.mark(hunter.bench.player, hunter.zombie(0.5D, 6.5D), 2_000L, 32D, 64);

    hunter.tick(AbilitySlot.SECOND);

    assertThat(chalk.marks(hunter.bench.player.uuid())).isEqualTo(1);
  }

  @Test
  void aMovingMobLeavesAMarkAtEachSpot() {
    HunterMob zombie = hunter.zombie(0.5D, 6.5D);
    trail.wounds.mark(hunter.bench.player, zombie, 2_000L, 32D, 64);
    hunter.tick(AbilitySlot.SECOND);

    zombie.moveTo(new Loc(hunter.bench.world, 4.5D, SignatureBench.Y, 6.5D));
    hunter.tick(AbilitySlot.SECOND);

    assertThat(chalk.marks(hunter.bench.player.uuid())).isEqualTo(2);
  }

  @Test
  void anUntrailedMobLeavesNothing() {
    hunter.zombie(0.5D, 6.5D);

    hunter.tick(AbilitySlot.SECOND);

    assertThat(chalk.marks(hunter.bench.player.uuid())).isZero();
  }
}
