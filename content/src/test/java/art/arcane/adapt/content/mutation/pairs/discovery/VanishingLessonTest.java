package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryXpResist;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Discovery leading Stealth, third ability: Vanishing Lesson drops a smoke cloud on a save. */
class VanishingLessonTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillDiscovery.class, SkillStealth.class));
    DiscoveryBench.learn(bench, "discovery", DiscoveryXpResist.ID, 1);
    bench.player.setLevel(30);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aSaveHidesYouFromNearbyMobs() {
    bench.ability("discovery", "stealth", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("discovery", "stealth", AbilitySlot.THIRD, VanishingLesson.class)).isNotNull();
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);

    assertThat(target(zombie).isCancelled()).isTrue();
  }

  @Test
  void aPlayerWhoHasNotLearnedItStaysSeen() {
    bench.kit.mutate("discovery", "stealth");
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);

    assertThat(target(zombie).isCancelled()).isFalse();
  }

  @Test
  void aHitThatIsNotSavedLeavesNoCloud() {
    bench.ability("discovery", "stealth", AbilitySlot.THIRD, 3);
    bench.player.setLevel(0);
    FakeLiving zombie = MutationKit.zombie(bench.world, 2.5D, SignatureBench.Y, 0.5D);

    DiscoveryBench.nearlyFatal(bench);
    bench.advance(1);

    assertThat(target(zombie).isCancelled()).isFalse();
  }

  private EntityTargetEvent target(FakeLiving zombie) {
    return bench.adapt.post(new EntityTargetEvent(zombie, bench.player, EntityTargetEvent.Reason.CLOSEST_PLAYER));
  }
}
