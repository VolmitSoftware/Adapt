package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeItem;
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

/** Seaborne leading Blocking, second ability: Ward Shell adds ward room behind a shield in the rain. */
class WardShellTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillBlocking.class, "blocking");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aShieldInTheRainBuildsExtraWard() {
    WardShell ability = sea.ability(AbilitySlot.SECOND, 1, WardShell.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();
    sea.bench.player.inventory().setOffHand(FakeItem.of("shield"));

    sea.bench.platform.fx().clear();
    ability.tick(sea.bench.player);
    var ripple = sea.bench.platform.fx().particles();
    assertThat(ripple).isNotEmpty().allMatch(p -> sea.bench.player.equals(p.viewer()));
    for (int tick = 1; tick < 10; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.absorption()).isEqualTo(2D);
    assertThat(sea.bench.platform.fx().particles()).isEqualTo(ripple);
  }

  @Test
  void withoutAShieldNothingBuilds() {
    WardShell ability = sea.ability(AbilitySlot.SECOND, 3, WardShell.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.rain();

    for (int tick = 0; tick < 10; tick++) {
      ability.tick(sea.bench.player);
    }

    assertThat(sea.bench.player.absorption()).isZero();
  }
}
