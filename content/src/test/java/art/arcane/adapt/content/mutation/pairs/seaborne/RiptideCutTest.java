package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Swords, first ability: Riptide Cut cuts the mobs a sword-wielding Hydro Jet passes. */
class RiptideCutTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillSwords.class, "swords");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aJetLandsTheEffect() {
    sea.ability(AbilitySlot.FIRST, 1, RiptideCut.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving zombie = sea.zombie(1D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    sea.jet();
    sea.bench.advance(3);

    assertThat(zombie.health()).isLessThan(20D);
  }

  @Test
  void withoutMaelstromThereIsNoJet() {
    sea.ability(AbilitySlot.FIRST, 3, RiptideCut.class);
    FakeLiving zombie = sea.zombie(1D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    sea.jet();
    sea.bench.advance(3);

    assertThat(zombie.health()).isEqualTo(20D);
  }

  @Test
  void aPlayerWhoHasNotLearnedItGetsNothing() {
    sea.mutateOnly();
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    FakeLiving zombie = sea.zombie(1D);
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    sea.jet();
    sea.bench.advance(3);

    assertThat(zombie.health()).isEqualTo(20D);
  }
}
