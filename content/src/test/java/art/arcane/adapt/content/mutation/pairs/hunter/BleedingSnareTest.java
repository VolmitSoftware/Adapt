package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTragOul;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Hunter leading Trag'Oul, second ability: Bleeding Snare drains a snared mob into you. */
class BleedingSnareTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "tragoul", SkillTragOul.class);
    hunter.bench.player.setHealth(10D);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aSnaredMobBleedsTwoAndAQuarterHeartsOverThreeSeconds() {
    hunter.learn(AbilitySlot.SECOND, 1);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(61);

    assertThat(zombie.damageTaken()).isCloseTo(4.5D, within(1.0E-6D));
    assertThat(hunter.bench.player.health()).isCloseTo(14.5D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDrainsThreeAndAHalfASecond() {
    hunter.learn(AbilitySlot.SECOND, 3);
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(85);

    assertThat(zombie.damageTaken()).isCloseTo(14D, within(1.0E-6D));
  }

  @Test
  void withoutTheAbilityTheSnareOnlyHolds() {
    hunter.mutateOnly();
    HunterMob zombie = hunter.zombie(0.5D, 2.5D);

    hunter.snared(zombie);
    hunter.bench.advance(85);

    assertThat(zombie.damageTaken()).isZero();
  }
}
