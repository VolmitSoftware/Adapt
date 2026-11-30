package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Unarmed, third ability: Tide Meditation fills Tidal Ward while you meditate wet. */
class TideMeditationTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillUnarmed.class, "unarmed");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void meditatingInTheRainFillsTheWard() {
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 1, TideMeditation.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();
    sea.bench.player.setSneaking(true);

    for (int tick = 0; tick < 6; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.absorption()).isPositive();
  }

  @Test
  void standingDryFillsNothing() {
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 3, TideMeditation.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.bench.player.setSneaking(true);

    for (int tick = 0; tick < 6; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.absorption()).isZero();
  }
}
