package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import art.arcane.adapt.platform.value.Id;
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

/** Unarmed leading Stealth, third ability: Smoke Clap blows smoke forward. */
class SmokeClapTest {
  @TempDir
  Path data;

  private SignatureBench bench;
  private UnarmedMoves moves;
  private FakeLiving zombie;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillUnarmed.class, SkillStealth.class));
    moves = new UnarmedMoves(bench);
    bench.player.holding(FakeItem.empty());
    zombie = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 2.5D);
  }

  @AfterEach
  void stop() {
    moves.close();
    bench.close();
  }

  private SmokeClap learn(int level) {
    bench.ability("unarmed", "stealth", AbilitySlot.THIRD, level);
    return bench.handler("unarmed", "stealth", AbilitySlot.THIRD, SmokeClap.class);
  }

  private void hideInSmoke() {
    PhantomDecoy decoy = bench.upgrade("stealth", PhantomDecoy.class, 1);
    decoy.smoke.release(bench.player, bench.player.location(), 1D, 2);
    bench.advance(1);
  }

  @Test
  void aClapInsideYourSmokeBlowsACloudOverTheMobAhead() {
    learn(1);
    hideInSmoke();

    moves.clap();
    bench.advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isTrue();
    assertThat(zombie.velocity().z()).isPositive();
  }

  @Test
  void theTopLevelBlowsTheCloudEightBlocks() {
    learn(3);
    hideInSmoke();
    FakeLiving far = MutationKit.zombie(bench.world, 0.5D, SignatureBench.Y, 8.5D);

    moves.clap();
    bench.advance(2);

    assertThat(far.hasEffect(Id.minecraft("blindness"))).isTrue();
  }

  @Test
  void aClapOutsideSmokeBlowsNothing() {
    learn(3);

    moves.clap();
    bench.advance(2);

    assertThat(zombie.hasEffect(Id.minecraft("blindness"))).isFalse();
  }
}
