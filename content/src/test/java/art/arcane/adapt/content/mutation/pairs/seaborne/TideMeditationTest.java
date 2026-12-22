package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.input.FakeBindings;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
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
    FakeBindings.uninstall();
  }

  @Test
  void youCanCarryTheWardOutOfTheRain() {
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 3, TideMeditation.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();
    sea.bench.player.setSneaking(true);
    for (int tick = 0; tick < 10; tick++) {
      ability.tick(sea.bench.player);
    }
    double full = sea.bench.player.absorption();
    assertThat(full).isGreaterThanOrEqualTo(8D);
    sea.bench.world.weather(false, false);
    sea.bench.world.rainFalls(false);
    sea.bench.player.setSneaking(false);
    for (int tick = 0; tick < 4; tick++) {
      ability.tick(sea.bench.player);
    }
    assertThat(sea.bench.player.absorption()).isEqualTo(full);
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
  void holdingAReboundKeyMeditatesWithoutSneaking() {
    FakeBindings keys = FakeBindings.install();
    keys.rebind(SeaborneDeclarations.Bindings.TIDE_MEDITATION);
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 1, TideMeditation.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();
    keys.press(sea.bench.player, SeaborneDeclarations.Bindings.TIDE_MEDITATION);

    for (int tick = 0; tick < 6; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.isSneaking()).isFalse();
    assertThat(sea.bench.player.absorption()).isPositive();
  }

  @Test
  void sneakingAloneDoesNotMeditateOnceTheKeyIsRebound() {
    FakeBindings.install().rebind(SeaborneDeclarations.Bindings.TIDE_MEDITATION);
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 1, TideMeditation.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();
    sea.bench.player.setSneaking(true);

    for (int tick = 0; tick < 6; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.absorption()).isZero();
  }

  @Test
  void theMeditationKeyListsTideMeditationAsItsOwner() {
    TideMeditation ability = sea.ability(AbilitySlot.THIRD, 1, TideMeditation.class);

    assertThat(SeaborneDeclarations.Bindings.TIDE_MEDITATION.ownedBy(ability.getId())).isTrue();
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
