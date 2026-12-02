package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Maelstrom;
import art.arcane.adapt.content.adaptation.tragoul.TragoulGlobe;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Seaborne leading Trag'oul, third ability: Thunder Pyre bursts mobs killed by Storm Strike lightning. */
class ThunderPyreTest {
  @TempDir
  Path data;

  private SeaBench sea;

  @BeforeEach
  void start() {
    sea = new SeaBench(data, SkillTragOul.class, "tragoul");
  }

  @AfterEach
  void stop() {
    sea.close();
  }

  @Test
  void aMobKilledByStormStrikeExplodes() {
    sea.ability(AbilitySlot.THIRD, 1, ThunderPyre.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    FakeLiving zombie = sea.zombie(1D);
    FakeLiving neighbour = sea.zombie(2.5D);

    sea.stormPunch(zombie, 1D);
    sea.bench.adapt.post(new EntityDeathEvent(zombie, sea.bench.player, sea.bench.player, sea.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    sea.bench.advance(1);

    assertThat(neighbour.health()).isLessThanOrEqualTo(17D);
  }

  @Test
  void aGlobeOfPainShareCallsNoBoltAndLeavesItOnTheMobYouHit() {
    sea.close();
    sea = new SeaBench(data, SkillTragOul.class, "tragoul", true);
    sea.ability(AbilitySlot.THIRD, 1, ThunderPyre.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    FakeLiving zombie = sea.zombie(1D);
    FakeLiving neighbour = sea.postingZombie(2.5D, PairAbility.owned(TragoulGlobe.ID, TragoulGlobe.class));

    sea.punch(zombie, 9D);

    assertThat(neighbour.damageTaken()).isPositive();
    assertThat(sea.bench.world.lightningStrikes()).containsExactly(zombie.location().position());
  }

  @Test
  void aKillWithoutLightningDoesNotExplode() {
    sea.ability(AbilitySlot.THIRD, 3, ThunderPyre.class);
    sea.bench.upgrade("seaborne", Maelstrom.class, 1);
    sea.inWater(false);
    FakeLiving zombie = sea.zombie(1D);
    FakeLiving neighbour = sea.zombie(2.5D);

    sea.punch(zombie, 1D);
    sea.bench.adapt.post(new EntityDeathEvent(zombie, sea.bench.player, sea.bench.player, sea.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
    sea.bench.advance(1);

    assertThat(neighbour.health()).isGreaterThan(17D);
  }
}
