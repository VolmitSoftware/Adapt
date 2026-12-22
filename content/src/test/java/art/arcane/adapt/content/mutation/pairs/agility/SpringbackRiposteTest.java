package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.swords.SwordsKit;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillSwords;
import art.arcane.adapt.testkit.FakeItem;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Swords, third ability: Springback Riposte arms a riposte with a recovery jump. */
class SpringbackRiposteTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillSwords.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecoveryJumpTowardTheAttackerArmsARiposte() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    SwordsRiposteWindow counter = SwordsKit.riposteWindow();
    assertThat(counter).isNotNull();
    double riposte = 1D + counter.getDamageBonus(counter.getActiveLevel(bench.player));
    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isCloseTo(8D * riposte, within(1.0E-9D));
    assertThat(SwordsKit.riposteArmed(bench.player)).isFalse();
    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  @Test
  void aJumpAwayFromTheAttackerArmsNothing() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_sword"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, -3.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  private void learn(int level) {
    bench.ability("agility", "swords", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
