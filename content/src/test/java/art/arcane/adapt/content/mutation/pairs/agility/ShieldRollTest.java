package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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

/** Agility leading Blocking, second ability: Shield Roll comes up into a braced stance. */
class ShieldRollTest {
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
  void aRollWithAShieldCutsTheNextShots() {
    learn(1);
    bench.player.inventory().setOffHand(FakeItem.tool("shield", 336));

    AgilityParents.fall(bench, 8F);
    EntityDamageByEntityEvent shot = AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D));

    assertThat(shot.damage()).isCloseTo(2.4D, within(1.0E-9D));
    bench.advance(41);
    assertThat(AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D)).damage()).isEqualTo(4D);
  }

  @Test
  void aRollWithoutAShieldBracesNothing() {
    learn(3);

    AgilityParents.fall(bench, 8F);

    assertThat(AgilityParents.shot(bench, AgilityMob.at(bench, "skeleton", 0.5D, 8.5D)).damage()).isEqualTo(4D);
  }

  private void learn(int level) {
    bench.ability("agility", "blocking", AbilitySlot.SECOND, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
