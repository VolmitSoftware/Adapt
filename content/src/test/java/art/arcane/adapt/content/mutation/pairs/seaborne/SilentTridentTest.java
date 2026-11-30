package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Stealth, third ability: Silent Trident turns unseen throws into Assassinate hits. */
class SilentTridentTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillStealth.class, "stealth");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aSneakingThrowHitsHalfAgainAtTheFirstLevel() {
    sea.ability(AbilitySlot.THIRD, 1, SilentTrident.class);
    sea.bench.player.setSneaking(true);

    assertThat(sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D).damage()).isEqualTo(15D);
  }

  @Test
  void theTopLevelDoublesTheHit() {
    sea.ability(AbilitySlot.THIRD, 3, SilentTrident.class);
    sea.bench.player.setSneaking(true);

    assertThat(sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D).damage()).isEqualTo(20D);
  }

  @Test
  void aThrowInTheOpenStaysWhole() {
    sea.ability(AbilitySlot.THIRD, 3, SilentTrident.class);

    assertThat(sea.tridentHit(sea.throwTrident(), sea.zombie(3D), 10D).damage()).isEqualTo(10D);
  }
}
