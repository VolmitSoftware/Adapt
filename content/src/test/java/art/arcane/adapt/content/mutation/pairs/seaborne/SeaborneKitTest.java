package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneInkVeil;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTridentMastery;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillHerbalism;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** What the Seaborne abilities read on a mutated line: kept originals, lent sources, throws and jets. */
class SeaborneKitTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillHerbalism.class, "herbalism");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void keptOriginalsWorkAtLevelOneAndSourcesWaitForTheirUpgrade() {
    sea.mutateOnly();

    assertThat(SeaborneKit.level(sea.bench.player, SeaborneInkVeil.ID)).isEqualTo(1);
    assertThat(SeaborneKit.level(sea.bench.player, SeaborneHydroJet.ID)).isZero();
    assertThat(SeaborneKit.stormLevel(sea.bench.player)).isZero();
  }

  @Test
  void maelstromLendsItsSources() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    assertThat(SeaborneKit.stormLevel(sea.bench.player)).isPositive();
    assertThat(SeaborneKit.level(sea.bench.player, SeaborneTridentMastery.ID)).isPositive();
  }

  @Test
  void aSneakWhileSwimmingAtJetSpeedIsAJetWithMaelstrom() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);

    PlayerToggleSneakEvent jet = sea.jet();

    assertThat(SeaborneKit.jetted(jet)).isTrue();
  }

  @Test
  void aThrownTridentNamesItsThrower() {
    sea.mutateOnly();

    FakeProjectile trident = sea.throwTrident();

    assertThat(SeaborneKit.thrower(trident)).isSameAs(sea.bench.player);
  }
}
