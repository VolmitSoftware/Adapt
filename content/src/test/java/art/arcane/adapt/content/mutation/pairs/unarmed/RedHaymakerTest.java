package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.tragoul.upgraded.CrimsonTide;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillTragOul;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.HurtCooldownMob;
import art.arcane.adapt.testkit.MutationKit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unarmed leading Tragoul, first ability: Red Haymaker spends blood on the finisher. */
class RedHaymakerTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillTragOul.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private RedHaymaker learn(int level) {
    bench.ability("unarmed", "tragoul", AbilitySlot.FIRST, level);
    return bench.handler("unarmed", "tragoul", AbilitySlot.FIRST, RedHaymaker.class);
  }

  private CrimsonTide tide(double blood) {
    CrimsonTide tide = bench.upgrade("tragoul", CrimsonTide.class, 1);
    tide.fill(bench.player, blood);
    return tide;
  }

  @Test
  void theFinisherSpendsStoredBloodAndTheTargetBleedsAtTheFirstLevel() {
    learn(1);
    CrimsonTide tide = tide(8D);

    moves.finish(zombie, 1);

    assertThat(tide.blood(bench.player)).isZero();
    assertThat(zombie.damageTaken()).isCloseTo(2D, within(1.0E-6D));
    bench.advance(80);
    assertThat(zombie.damageTaken()).isCloseTo(4D, within(1.0E-6D));
  }

  @Test
  void theBleedTakesTheHurtCooldownOfTheAttackersSwings() {
    HurtCooldownMob guarded = HurtCooldownMob.zombie(bench.world, -0.5D, SignatureBench.Y, 2.5D);
    learn(1);
    tide(8D);
    moves.finish(guarded, 1);
    double finished = guarded.damageTaken();

    for (int second = 0; second < 4; second++) {
      guarded.tick(20);
      bench.advance(19);
      guarded.damage(5D, bench.player);
      bench.advance(1);
    }

    assertThat(finished).isPositive();
    assertThat(guarded.damageTaken()).isCloseTo(finished + 20D, within(1.0E-6D));
  }

  @Test
  void theTopLevelHitsHarderPerHeart() {
    learn(3);
    tide(8D);

    moves.finish(zombie, 1);

    assertThat(zombie.damageTaken()).isCloseTo(6D, within(1.0E-6D));
  }

  @Test
  void withoutCrimsonTideTheFinisherAddsNothing() {
    learn(3);

    moves.finish(zombie, 1);

    assertThat(zombie.damageTaken()).isZero();
  }
}
