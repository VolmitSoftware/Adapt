package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.seaborrne.upgraded.Leviathan;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Seaborne leading Swords, second ability: Tidal Edge Ward refills Tidal Ward on wet sword kills. */
class TidalEdgeWardTest {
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
  void aWetSwordKillAddsWard() {
    sea.ability(AbilitySlot.SECOND, 1, TidalEdgeWard.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);
    sea.inWater(false);

    kill();

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isEqualTo(2D);
  }

  @Test
  void aDryKillAddsNothing() {
    sea.ability(AbilitySlot.SECOND, 3, TidalEdgeWard.class);
    sea.bench.upgrade("seaborne", Leviathan.class, 1);

    kill();

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isZero();
  }

  @Test
  void withoutLeviathanThereIsNoWard() {
    sea.ability(AbilitySlot.SECOND, 3, TidalEdgeWard.class);
    sea.inWater(false);

    kill();

    assertThat(SeaborneKit.ward().held(sea.bench.player)).isZero();
  }

  private void kill() {
    sea.bench.player.inventory().setMainHand(FakeItem.tool("iron_sword", 250));
    sea.bench.adapt.post(new EntityDeathEvent(sea.zombie(1D), sea.bench.player, sea.bench.player, sea.bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
  }
}
