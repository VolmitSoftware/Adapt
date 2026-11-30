package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.testkit.FakeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Blocking, third ability: Lesson Learned pays Experimental Resistance with the shield. */
class LessonLearnedTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillBlocking.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveWithAShieldInHandWearsTheShieldInsteadOfTheLevels() {
    bench.ability("discovery", "blocking", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("discovery", "blocking", AbilitySlot.THIRD, LessonLearned.class)).isNotNull();
    FakeItem shield = FakeItem.tool("shield", 336);
    bench.player.holding(shield);

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.damage()).isLessThan(15D);
    assertThat(bench.player.level()).isEqualTo(30);
    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(50);
  }

  @Test
  void theTopLevelWearsTheShieldLess() {
    bench.ability("discovery", "blocking", AbilitySlot.THIRD, 3);
    bench.player.holding(FakeItem.tool("shield", 336));

    nearlyFatal();

    assertThat(bench.player.inventory().mainHand().damage()).isEqualTo(30);
  }

  @Test
  void withoutAShieldTheSaveTakesLevels() {
    bench.ability("discovery", "blocking", AbilitySlot.THIRD, 3);

    EntityDamageEvent hit = nearlyFatal();

    assertThat(hit.damage()).isLessThan(15D);
    assertThat(bench.player.level()).isLessThan(30);
  }

  @Test
  void aPlayerWhoHasNotLearnedItPaysInLevels() {
    bench.kit.mutate("discovery", "blocking");
    bench.player.holding(FakeItem.tool("shield", 336));

    nearlyFatal();

    assertThat(bench.player.level()).isLessThan(30);
    assertThat(bench.player.inventory().mainHand().damage()).isZero();
  }

  private EntityDamageEvent nearlyFatal() {
    return DiscoveryBench.nearlyFatal(bench);
  }
}
