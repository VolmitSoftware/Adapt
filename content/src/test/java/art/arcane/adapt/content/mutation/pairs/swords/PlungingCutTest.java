package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Featherweight;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Swords leading Kinetics, first ability: Plunging Cut adds your fall to the crimson slash. */
class PlungingCutTest {
  private static final double SLASH = 3.5D;

  @TempDir
  Path data;

  private LungeBench swords;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    swords = new LungeBench(data, List.of(SkillSwords.class, SkillKinetics.class));
    zombie = MutationKit.zombie(swords.bench.world, 0.5D, 61D, 2.5D);
    zombie.setHealth(200D);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void theSlashAddsTheDistanceFallen() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.FIRST, 1);
    assertThat(swords.bench.handler("swords", "kinetics", AbilitySlot.FIRST, PlungingCut.class)).isNotNull();
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.fillFlow(zombie);
    swords.bench.player.setFallDistance(2F);

    EntityDamageByEntityEvent slash = swords.crit(zombie);

    assertThat(slash.damage()).isCloseTo(4D + 2D + SLASH, within(1.0E-9D));
  }

  @Test
  void theFirstLevelCapsTheFallAtThree() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.FIRST, 1);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.fillFlow(zombie);
    swords.bench.player.setFallDistance(20F);

    assertThat(swords.crit(zombie).damage()).isCloseTo(4D + 3D + SLASH, within(1.0E-9D));
  }

  @Test
  void theTopLevelTakesUpToEight() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.FIRST, 3);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.fillFlow(zombie);
    swords.bench.player.setFallDistance(20F);

    assertThat(swords.crit(zombie).damage()).isCloseTo(4D + 8D + SLASH, within(1.0E-9D));
  }

  @Test
  void aShortHopAddsNothing() {
    swords.bench.ability("swords", "kinetics", AbilitySlot.FIRST, 3);
    swords.bench.upgrade("kinetics", Featherweight.class, 1);
    swords.fillFlow(zombie);
    swords.bench.player.setFallDistance(1F);

    assertThat(swords.crit(zombie).damage()).isCloseTo(4D + SLASH, within(1.0E-9D));
  }
}
