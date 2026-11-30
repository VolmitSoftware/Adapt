package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Blocking leading Discovery, first ability: Known Foe doubles stacks against studied species. */
class KnownFoeTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aSpeciesWithTenNotedKillsGivesTwoStacksABlock() {
    shield.ability(AbilitySlot.FIRST, 1, KnownFoe.class);
    study(10);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(2);
  }

  @Test
  void theTopLevelNeedsOnlyFourKills() {
    shield.ability(AbilitySlot.FIRST, 3, KnownFoe.class);
    study(4);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.blocked(attacker, 3D);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(4);
  }

  @Test
  void anUnstudiedSpeciesGivesOneStack() {
    shield.ability(AbilitySlot.FIRST, 3, KnownFoe.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);

    assertThat(ShieldAbility.Guard.stacks(shield.bench.player)).isEqualTo(1);
  }

  private void study(int kills) {
    SpeciesNotes.record(profile(), Id.minecraft("zombie"), kills * 0.15D, 99D);
  }

  private PlayerProfile profile() {
    return shield.bench.handler("blocking", "discovery", AbilitySlot.FIRST, KnownFoe.class).getPlayer(shield.bench.player);
  }
}
