package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.skill.SkillBlocking;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Blocking, third ability: Vanish Guard parries the first hit taken while melded. */
class VanishGuardTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillBlocking.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void theFirstHitWhileMeldedIsParriedAndRevealsYou() {
    bench.ability("stealth", "blocking", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "blocking", AbilitySlot.THIRD, VanishGuard.class)).isNotNull();
    PairTests.meld(bench);
    StealthPairMob mob = PairTests.mob(bench);

    assertThat(PairTests.strike(bench, mob, bench.player, 6D).isCancelled()).isTrue();
    assertThat(PairTests.strike(bench, mob, bench.player, 6D).isCancelled()).as("cooldown").isFalse();
  }

  @Test
  void aHitWhileSeenIsTakenWhole() {
    bench.ability("stealth", "blocking", AbilitySlot.THIRD, 3);
    bench.upgrade("stealth", UmbralForm.class, 1);

    assertThat(PairTests.strike(bench, PairTests.mob(bench), bench.player, 6D).isCancelled()).isFalse();
  }
}
