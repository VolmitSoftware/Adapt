package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillBlocking;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Blocking, first ability: Kite Shield blocks shots from behind while sprinting. */
class KiteShieldTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aShotFromBehindHitsTheShield() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setSprinting(true);

    assertThat(AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, -8.5D)).isCancelled()).isTrue();

    assertThat(bench.player.inventory().offHand().damage()).isGreaterThan(0);
  }

  @Test
  void aShotFromTheFrontStillLands() {
    learn(3);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));
    bench.player.setSprinting(true);

    assertThat(AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D)).isCancelled()).isFalse();
  }

  private void learn(int level) {
    bench.ability("agility", "blocking", AbilitySlot.FIRST, level);
  }
}
