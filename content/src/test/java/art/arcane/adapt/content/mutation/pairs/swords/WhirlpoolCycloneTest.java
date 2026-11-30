package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillSeaborne;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Seaborne, first ability: Whirlpool Cyclone drags creatures in and bleeds wet ones longer. */
class WhirlpoolCycloneTest {
  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;
  private FakeLiving straggler;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillSeaborne.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 1.5D);
    zombie.setHealth(200D);
    straggler = MutationKit.zombie(swords.bench.world, 0.5D, 61D, -2D);
    straggler.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aSlashInWaterDragsCreaturesIn() {
    swords.bench.ability("swords", "seaborne", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "seaborne", AbilitySlot.FIRST, WhirlpoolCyclone.class)).isNotNull();
    swords.bench.player.setInWater(true);
    swords.fillFlow(zombie);

    swords.crit(zombie);

    assertThat(straggler.velocity().z()).isPositive();
  }

  @Test
  void aWetTargetKeepsBleedingAfterTheSlashBleedEnds() {
    swords.bench.ability("swords", "seaborne", AbilitySlot.FIRST, 3);
    swords.bench.player.setInWater(true);
    zombie.setInWater(true);
    swords.fillFlow(zombie);
    swords.crit(zombie);
    swords.bench.advance(104);
    double afterSlashBleed = zombie.damageTaken();

    swords.bench.advance(40);

    assertThat(zombie.damageTaken()).isGreaterThan(afterSlashBleed);
  }

  @Test
  void aSlashOnDryLandPullsNothing() {
    swords.bench.ability("swords", "seaborne", AbilitySlot.FIRST, 3);
    swords.fillFlow(zombie);

    swords.crit(zombie);

    assertThat(straggler.velocity().z()).isZero();
  }
}
