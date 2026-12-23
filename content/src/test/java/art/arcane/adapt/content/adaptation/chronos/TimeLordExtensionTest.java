package art.arcane.adapt.content.adaptation.chronos;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.engine.preference.PlayerPreferences;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Time Lord takes the place of Time in a Bottle, so it also carries its extension for Time Bombs. */
class TimeLordExtensionTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aTimeBombTakesTheExtensionTimeLordIsSetTo() {
    bench.ability("discovery", "chronos", AbilitySlot.THIRD, 3);
    TimeLord lord = bench.upgrade("chronos", TimeLord.class, 1);
    assertThat(ChronosBottle.extension(bench.player, ChronosBottle.CostKind.BOMB))
        .isEqualTo(ChronosTimeInABottle.Extension.OFF);

    assertThat(PlayerPreferences.set(lord, bench.profile, ChronosTimeInABottle.EXTENSION,
        ChronosTimeInABottle.Extension.FOUR)).isTrue();
    assertThat(ChronosBottle.extension(bench.player, ChronosBottle.CostKind.BOMB)).as("nothing to pay with")
        .isEqualTo(ChronosTimeInABottle.Extension.OFF);
    bench.player.setLevel(20);
    assertThat(ChronosBottle.extension(bench.player, ChronosBottle.CostKind.BOMB)).as("levels can pay")
        .isEqualTo(ChronosTimeInABottle.Extension.FOUR);
    bench.player.setLevel(0);
    bench.player.inventory().setItem(5, ChronoTimeBottle.withStoredSeconds(40D));
    assertThat(ChronosBottle.extension(bench.player, ChronosBottle.CostKind.BOMB)).as("the bottle pays")
        .isEqualTo(ChronosTimeInABottle.Extension.TWO);
  }
}
