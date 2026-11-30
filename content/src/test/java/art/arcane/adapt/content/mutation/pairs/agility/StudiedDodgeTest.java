package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillDiscovery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Agility leading Discovery, third ability: Studied Dodge dodges a studied shooter even while walking. */
class StudiedDodgeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillDiscovery.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aStudiedShooterMissesAWalkingPlayerSometimes() {
    learn(1);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 0.5D, 6.5D);
    AgilityParents.move(bench);

    int dodged = 0;
    for (int shot = 0; shot < 200; shot++) {
      dodged += AgilityParents.shot(bench, skeleton).isCancelled() ? 1 : 0;
    }

    assertThat(dodged).isBetween(60, 140);
  }

  @Test
  void anUnstudiedShooterAlwaysHitsAWalkingPlayer() {
    learn(3);
    AgilityMob skeleton = AgilityMob.at(bench, "skeleton", 6.5D, 0.5D);
    AgilityParents.move(bench);

    for (int shot = 0; shot < 50; shot++) {
      assertThat(AgilityParents.shot(bench, skeleton).isCancelled()).isFalse();
    }
  }

  private void learn(int level) {
    bench.ability("agility", "discovery", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
