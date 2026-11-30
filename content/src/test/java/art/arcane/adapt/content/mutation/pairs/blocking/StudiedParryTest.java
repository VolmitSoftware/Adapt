package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Discovery, second ability: Studied Parry banks Field Notes from parries. */
class StudiedParryTest {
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
  void aParryCountsOneKillOfTheSpecies() {
    shield.ability(AbilitySlot.SECOND, 1, StudiedParry.class);

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(banked()).isCloseTo(0.15D, within(0.001D));
  }

  @Test
  void theTopLevelCountsThreeKills() {
    shield.ability(AbilitySlot.SECOND, 3, StudiedParry.class);

    shield.parry(shield.zombie(0.5D, 2.5D));

    assertThat(banked()).isCloseTo(0.45D, within(0.001D));
  }

  @Test
  void aPlainBlockTeachesNothing() {
    shield.ability(AbilitySlot.SECOND, 3, StudiedParry.class);

    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);

    assertThat(banked()).isZero();
  }

  private double banked() {
    return SpeciesNotes.bankedBonus(profile(), Id.minecraft("zombie"), 99D);
  }

  private PlayerProfile profile() {
    return shield.bench.handler("blocking", "discovery", AbilitySlot.SECOND, StudiedParry.class).getPlayer(shield.bench.player);
  }
}
