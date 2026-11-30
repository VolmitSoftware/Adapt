package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.skill.SkillHunter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Hunter, third ability: Riposte Focus fills Predator Focus on the riposted attacker. */
class RiposteFocusTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillHunter.class, "hunter", AbilitySlot.THIRD);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void theTopLevelFillsTheWholeFocus() {
    swords.ability(3);
    assertThat(swords.handler(RiposteFocus.class)).isNotNull();
    ApexPredator apex = swords.bench.upgrade("hunter", ApexPredator.class, 1);
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);

    int cap = apex.getRampCap(1);
    assertThat(apex.petHit(swords.bench.player, swords.zombie)).isEqualTo(cap);
  }

  @Test
  void theFirstLevelFillsAboutHalf() {
    swords.ability(1);
    ApexPredator apex = swords.bench.upgrade("hunter", ApexPredator.class, 3);
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);

    int cap = apex.getRampCap(3);
    int next = apex.petHit(swords.bench.player, swords.zombie);
    assertThat(next).isGreaterThanOrEqualTo(cap / 2).isLessThan(cap);
  }

  @Test
  void aPlainHitBuildsOneStack() {
    swords.ability(3);
    ApexPredator apex = swords.bench.upgrade("hunter", ApexPredator.class, 1);
    swords.riposteWindow();

    swords.hit(swords.zombie, 4D);

    assertThat(apex.petHit(swords.bench.player, swords.zombie)).isEqualTo(2);
  }
}
