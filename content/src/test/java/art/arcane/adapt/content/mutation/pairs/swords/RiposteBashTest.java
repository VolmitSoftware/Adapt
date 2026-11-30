package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Swords leading Blocking, second ability: Riposte Bash throws back the other mobs around you. */
class RiposteBashTest {
  @TempDir
  Path data;

  private RiposteBench swords;

  @BeforeEach
  void start() {
    swords = new RiposteBench(data, SkillBlocking.class, "blocking", AbilitySlot.SECOND);
  }

  @AfterEach
  void stop() {
    swords.close();
  }

  @Test
  void aRiposteShovesTheMobBesideYou() {
    swords.ability(1);
    assertThat(swords.handler(RiposteBash.class)).isNotNull();
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);
    swords.armByBlock();

    swords.hit(swords.zombie, 4D);

    assertThat(side.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void theTopLevelReachesFarther() {
    FakeLiving far = MutationKit.zombie(swords.bench.world, 3.8D, 61D, 0.5D);
    swords.ability(1);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);
    assertThat(far.velocity().x()).isEqualTo(0D);

    swords.ability(3);
    swords.armByBlock();
    swords.hit(swords.zombie, 4D);

    assertThat(far.velocity().x()).isGreaterThan(0D);
  }

  @Test
  void aPlainHitShovesNothing() {
    swords.ability(3);
    swords.riposteWindow();
    FakeLiving side = MutationKit.zombie(swords.bench.world, 2D, 61D, 0.5D);

    swords.hit(swords.zombie, 4D);

    assertThat(side.velocity().x()).isEqualTo(0D);
  }
}
