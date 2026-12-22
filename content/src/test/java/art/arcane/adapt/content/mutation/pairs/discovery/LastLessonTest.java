package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;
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

/** Discovery leading Swords, second ability: Last Lesson heals on the first sword hit after a save. */
class LastLessonTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillSwords.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
    bench.player.holding(FakeItem.tool("iron_sword", 250));
    zombie = MutationKit.zombie(bench.world, 1.5D, SignatureBench.Y, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstSwordHitAfterASaveHealsPartOfItsDamage() {
    bench.ability("discovery", "swords", AbilitySlot.SECOND, 1);
    assertThat(bench.handler("discovery", "swords", AbilitySlot.SECOND, LastLesson.class)).isNotNull();
    DiscoveryBench.nearlyFatal(bench);
    bench.player.setHealth(5D);

    bench.kit.hit(bench.player, zombie, 10D, false);
    assertThat(bench.player.health()).isCloseTo(9D, within(1.0E-6D));

    bench.kit.hit(bench.player, zombie, 10D, false);
    assertThat(bench.player.health()).isCloseTo(9D, within(1.0E-6D));
  }

  @Test
  void theTopLevelHealsSeventyPercent() {
    bench.ability("discovery", "swords", AbilitySlot.SECOND, 3);
    DiscoveryBench.nearlyFatal(bench);
    bench.player.setHealth(5D);

    bench.kit.hit(bench.player, zombie, 10D, false);

    assertThat(bench.player.health()).isCloseTo(12D, within(1.0E-6D));
  }

  @Test
  void aHitWithoutASaveHealsNothing() {
    bench.ability("discovery", "swords", AbilitySlot.SECOND, 3);
    bench.player.setHealth(5D);

    bench.kit.hit(bench.player, zombie, 10D, false);

    assertThat(bench.player.health()).isCloseTo(5D, within(1.0E-6D));
  }
}
