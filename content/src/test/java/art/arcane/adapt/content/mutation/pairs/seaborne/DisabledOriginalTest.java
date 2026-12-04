package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneHydroJet;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneTidalWard;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** An original disabled in config still works through the upgrade that replaces it on a mutated line. */
class DisabledOriginalTest {
  @TempDir
  Path data;

  @Test
  void aMaelstromJetLandsJetLanceWithHydroJetDisabled() {
    SeaBench sea = new SeaBench(data, SkillKinetics.class, "kinetics");
    try {
      sea.ability(AbilitySlot.FIRST, 1, JetLance.class);
      sea.bench.upgrade("seaborne", Maelstrom.class, 1);
      disable(sea, SeaborneHydroJet.ID);
      FakeLiving zombie = sea.zombie(1D);
      sea.bench.player.inventory().setMainHand(FakeItem.tool("trident", 250));
      sea.jet();
      sea.bench.advance(3);

      assertThat(zombie.health()).isLessThan(20D);
    } finally {
      sea.close();
    }
  }

  @Test
  void maelstromLendsStormStrikeItsLevelWithStormStrikeDisabled() {
    SeaBench sea = new SeaBench(data, SkillKinetics.class, "kinetics");
    try {
      sea.mutateOnly();
      sea.bench.upgrade("seaborne", Maelstrom.class, 1);
      disable(sea, SeaborneStormStrike.ID);

      assertThat(SeaborneKit.stormLevel(sea.bench.player)).isPositive();
    } finally {
      sea.close();
    }
  }

  @Test
  void leviathanBuildsWardShellWithTidalWardDisabled() {
    SeaBench sea = new SeaBench(data, SkillBlocking.class, "blocking");
    try {
      WardShell ability = sea.ability(AbilitySlot.SECOND, 1, WardShell.class);
      sea.bench.upgrade("seaborne", Leviathan.class, 1);
      disable(sea, SeaborneTidalWard.ID);
      sea.rain();
      sea.bench.player.inventory().setOffHand(FakeItem.of("shield"));

      for (int tick = 0; tick < 10; tick++) {
        ability.tick(sea.bench.player);
      }

      assertThat(sea.bench.player.absorption()).isEqualTo(2D);
    } finally {
      sea.close();
    }
  }

  private static void disable(SeaBench sea, Id original) {
    ((AdaptationConfig) sea.bench.registry.getAdaptation(original).getConfig()).enabled = false;
  }
}
