package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.event.entity.DamageCause;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Unarmed, first ability: Cornered Brawler punches harder when hurt and feeds the combo. */
class CorneredBrawlerTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "unarmed", SkillUnarmed.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", BloodFrenzy.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aHurtPunchLandsHarder() {
    double plain = punch(4D);
    hunter.relearn(AbilitySlot.FIRST, 1);

    assertThat(punch(4D)).isGreaterThan(plain);
  }

  @Test
  void theTopLevelPunchesHarderStill() {
    hunter.relearn(AbilitySlot.FIRST, 1);
    double first = punch(4D);
    hunter.relearn(AbilitySlot.FIRST, 3);

    assertThat(punch(4D)).isGreaterThan(first);
  }

  @Test
  void aFrenziedHitBuildsComboStacks() {
    hunter.bench.upgrade("unarmed", UnbrokenCombo.class, 1);
    hunter.relearn(AbilitySlot.FIRST, 3);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);
    double oneStack = hunter.hit(zombie, 10D).damage() - 10D;

    hunter.struck(DamageCause.ENTITY_ATTACK, "mob_attack", 2D);

    assertThat(hunter.hit(zombie, 10D).damage() - 10D).isGreaterThan(oneStack * 2D);
  }

  private double punch(double health) {
    hunter.bench.player.setHealth(health);
    return hunter.hit(hunter.zombie(0.5D, 2.5D), 10D).damage();
  }
}
