package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.ExplorersLuck;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.engine.player.PlayerApi;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Discovery leading Hunter, first ability: Studied Prey marks a studied creature for more Field Notes damage. */
class StudiedPreyTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillHunter.class));
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 4.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedCreatureTakesMoreOfTheFieldNotesBonus() {
    study(1);

    double damage = bench.kit.hit(bench.player, zombie, 5D, false).damage();

    assertThat(damage).isCloseTo(6.25D, within(1.0E-6D));
  }

  @Test
  void theTopLevelDoublesTheBonus() {
    study(3);

    double damage = bench.kit.hit(bench.player, zombie, 5D, false).damage();

    assertThat(damage).isCloseTo(7D, within(1.0E-6D));
  }

  @Test
  void anUnstudiedCreatureTakesTheUsualBonus() {
    bench.ability("discovery", "hunter", AbilitySlot.FIRST, 3);
    bank();

    double damage = bench.kit.hit(bench.player, zombie, 5D, false).damage();

    assertThat(damage).isCloseTo(6D, within(1.0E-6D));
  }

  private void bank() {
    bench.upgrade("discovery", ExplorersLuck.class, 3);
    SpeciesNotes.record(PlayerApi.profile(bench.profile), zombie.type(), 1D, 10D);
  }

  private void study(int level) {
    bench.ability("discovery", "hunter", AbilitySlot.FIRST, level);
    bank();
    StudiedPrey prey = bench.handler("discovery", "hunter", AbilitySlot.FIRST, StudiedPrey.class);
    prey.getConfig().studyMillis = 0L;
    prey.onTick();
    bench.advance(2);
  }
}
