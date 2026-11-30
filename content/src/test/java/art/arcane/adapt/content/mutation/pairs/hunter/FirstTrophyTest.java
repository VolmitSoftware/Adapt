package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Discovery, second ability: First Trophy makes new species clean trophy kills. */
class FirstTrophyTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void firstKillsOfNewSpeciesRollTrophiesWithoutSneaking() {
    hunter.learn(AbilitySlot.SECOND, 3);
    learnParents();

    assertThat(trophiesFromFirstKills()).isGreaterThan(0);
  }

  @Test
  void aSpeciesAlreadyInFieldNotesRollsNothing() {
    hunter.learn(AbilitySlot.SECOND, 3);
    learnParents();
    FirstTrophy ability = hunter.bench.handler("hunter", "discovery", AbilitySlot.SECOND, FirstTrophy.class);
    SpeciesNotes.record(ability.getPlayer(hunter.bench.player), Id.minecraft("zombie"), 1D, 10D);

    for (int i = 0; i < 200; i++) {
      hunter.kill(hunter.zombie(0.5D, 2.5D));
    }

    assertThat(hunter.count("rotten_flesh")).isZero();
  }

  @Test
  void withoutTheAbilityNewSpeciesRollNothing() {
    hunter.mutateOnly();
    learnParents();

    assertThat(trophiesFromFirstKills()).isZero();
  }

  private void learnParents() {
    hunter.bench.upgrade("hunter", StalkersTrail.class, 3);
    hunter.bench.upgrade("discovery", ExplorersLuck.class, 1);
  }

  private int trophiesFromFirstKills() {
    String[] kinds = {"cow", "pig", "sheep", "chicken", "rabbit", "goat", "horse", "llama", "fox", "wolf", "cat",
        "panda", "turtle", "frog", "camel", "sniffer", "armadillo", "mooshroom", "donkey", "mule"};
    for (String kind : kinds) {
      hunter.kill(hunter.mob(kind, 0.5D, 2.5D));
    }
    return hunter.count("leather");
  }
}
