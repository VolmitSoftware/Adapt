package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.entity.AttributeMod;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Agility, second ability: Current Wind carries swim speed onto land. */
class CurrentWindTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillAgility.class, "agility");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void sprintSwimmingCarriesSpeedOntoLand() {
    CurrentWind ability = sea.ability(AbilitySlot.SECOND, 1, CurrentWind.class);
    long now = System.currentTimeMillis();
    sea.inWater(true);
    sea.bench.player.setSprinting(true);
    for (int tick = 0; tick < 6; tick++) {
      ability.step(sea.bench.player, now);
    }
    sea.bench.player.setInWater(false);
    sea.bench.player.setSwimming(false);
    sea.bench.player.setOnGround(true);

    ability.step(sea.bench.player, now + 500L);

    assertThat(speed(ability)).isNotNull();
  }

  @Test
  void runningWithoutSwimmingCarriesNothing() {
    CurrentWind ability = sea.ability(AbilitySlot.SECOND, 3, CurrentWind.class);
    sea.bench.player.setSprinting(true);
    sea.bench.player.setOnGround(true);

    ability.step(sea.bench.player, System.currentTimeMillis());

    assertThat(speed(ability)).isNull();
  }

  private AttributeMod speed(CurrentWind ability) {
    return sea.bench.player.modifier(Attributes.MOVEMENT_SPEED,
        AdaptAttributeService.get().modifierKey(ability.getId().toString(), "current-wind"));
  }
}
