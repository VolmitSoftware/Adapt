package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.Deathless;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** TragOul leading Unarmed, third ability: Marrow Jab loads your next punch after Marrow Armor absorbs a hit. */
class MarrowJabTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillTragOul.class, SkillUnarmed.class));
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    zombie = OverflowHealBench.zombie(bench, 1.5D, 0.5D);
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anAbsorbedHitLoadsOnePunch() {
    bench.ability("tragoul", "unarmed", AbilitySlot.THIRD, 1);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    assertThat(bench.handler("tragoul", "unarmed", AbilitySlot.THIRD, MarrowJab.class)).isNotNull();
    OverflowHealBench.bones(bench, 2);
    OverflowHealBench.struck(bench, zombie, 8D);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(7D);
    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }

  @Test
  void theTopLevelLoadsMore() {
    bench.ability("tragoul", "unarmed", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.bones(bench, 2);
    OverflowHealBench.struck(bench, zombie, 8D);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(10D);
  }

  @Test
  void withoutAnAbsorbThePunchStaysPlain() {
    bench.ability("tragoul", "unarmed", AbilitySlot.THIRD, 3);
    OverflowHealBench.learn(bench, "tragoul", Deathless.class, 3);
    OverflowHealBench.struck(bench, zombie, 8D);

    assertThat(bench.kit.hit(bench.player, zombie, 4D, false).damage()).isEqualTo(4D);
  }
}
