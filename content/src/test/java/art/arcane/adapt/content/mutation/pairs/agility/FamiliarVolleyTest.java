package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillChronos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Chronos, third ability: Familiar Volley makes a remembered shooter miss more. */
class FamiliarVolleyTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillChronos.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRememberedShooterMissesMoreOften() {
    learn(3);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);
    bench.player.setSprinting(true);
    while (!AgilityParents.shot(bench, skeleton).isCancelled()) {
      bench.player.setSprinting(true);
    }

    int dodged = 0;
    for (int shot = 0; shot < 300; shot++) {
      dodged += AgilityParents.shot(bench, skeleton).isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isGreaterThan(160);
  }

  @Test
  void aWalkingPlayerGetsNoEdge() {
    learn(3);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 8.5D);

    for (int shot = 0; shot < 50; shot++) {
      assertThat(AgilityParents.shot(bench, skeleton).isCancelled()).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("agility", "chronos", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
