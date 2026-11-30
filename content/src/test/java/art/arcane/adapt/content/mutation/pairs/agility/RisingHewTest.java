package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillAxes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Agility leading Axes, third ability: Rising Hew arms an axe hit with a recovery jump. */
class RisingHewTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillAgility.class, SkillAxes.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aRecoveryJumpArmsTheNextAxeHit() {
    learn(1);
    bench.player.holding(FakeItem.of("iron_axe"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);
    AgilityParents.struck(bench, zombie);

    AgilityParents.jump(bench);
    EntityDamageByEntityEvent hit = bench.kit.hit(bench.player, zombie, 5D, false);

    assertThat(hit.damage()).isCloseTo(7D, within(1.0E-9D));
  }

  @Test
  void anAxeHitWithoutTheJumpIsPlain() {
    learn(3);
    bench.player.holding(FakeItem.of("iron_axe"));
    AgilityMob zombie = AgilityMob.at(bench, "zombie", 0.5D, 2.5D);

    assertThat(bench.kit.hit(bench.player, zombie, 5D, false).damage()).isEqualTo(5D);
  }

  private void learn(int level) {
    bench.ability("agility", "axes", AbilitySlot.THIRD, level);
    AgilityParents.learn(bench, "agility", Untouchable.class, 1);
  }
}
