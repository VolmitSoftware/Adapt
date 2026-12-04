package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.skill.SkillChronos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Chronos, third ability: Breath Bank banks spare air into Time in a Bottle. */
class BreathBankTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillChronos.class, "chronos");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void spareAirFillsTheBottle() {
    BreathBank ability = sea.ability(AbilitySlot.THIRD, 3, BreathBank.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.bench.upgrade("chronos", TimeLord.class, 1);
    sea.inWater(true);
    sea.bench.player.inventory().setItem(0, ChronoTimeBottle.withStoredSeconds(0D));

    ability.bank(sea.bench.player);
    ability.bank(sea.bench.player);

    assertThat(ChronoTimeBottle.getStoredSeconds(sea.bench.player.inventory().item(0))).isEqualTo(1D);
  }

  @Test
  void aFullBottleHandsTheTimeToTheNextOne() {
    BreathBank ability = sea.ability(AbilitySlot.THIRD, 3, BreathBank.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.bench.upgrade("chronos", TimeLord.class, 1);
    sea.inWater(true);
    sea.bench.player.inventory().setItem(0, ChronoTimeBottle.withStoredSeconds(600D));
    sea.bench.player.inventory().setItem(1, ChronoTimeBottle.withStoredSeconds(0D));

    ability.bank(sea.bench.player);
    ability.bank(sea.bench.player);

    assertThat(ChronoTimeBottle.getStoredSeconds(sea.bench.player.inventory().item(1))).isEqualTo(1D);
  }

  @Test
  void onLandNothingIsBanked() {
    BreathBank ability = sea.ability(AbilitySlot.THIRD, 3, BreathBank.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.bench.upgrade("chronos", TimeLord.class, 1);
    sea.bench.player.inventory().setItem(0, ChronoTimeBottle.withStoredSeconds(0D));

    ability.bank(sea.bench.player);
    ability.bank(sea.bench.player);

    assertThat(ChronoTimeBottle.getStoredSeconds(sea.bench.player.inventory().item(0))).isZero();
  }
}
