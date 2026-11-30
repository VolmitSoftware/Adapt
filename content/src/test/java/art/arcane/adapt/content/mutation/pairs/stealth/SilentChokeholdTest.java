package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.content.skill.SkillUnarmed;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Unarmed, first ability: Silent Chokehold turns an unseen punch into an Assassinate. */
class SilentChokeholdTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillUnarmed.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenPunchStrikesWithFistDamageTimesTheMultiplier() {
    double plain = plain();
    bench.kit.learn("stealth", "unarmed", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "unarmed", AbilitySlot.FIRST, SilentChokehold.class)).isNotNull();

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 1D, false).damage()).isGreaterThan(plain);
  }

  @Test
  void aSeenPunchIsOrdinary() {
    bench.ability("stealth", "unarmed", AbilitySlot.FIRST, 3);
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 6D);

    assertThat(bench.kit.hit(bench.player, PairTests.mob(bench), 1D, false).damage()).isEqualTo(1D);
  }

  /** An unseen punch's damage for a mutated player who has not learned the ability. */
  private double plain() {
    bench.kit.mutate("stealth", "unarmed");
    bench.player.setAttributeBase(Attributes.ATTACK_DAMAGE, 6D);
    PairTests.unseen(bench);
    return bench.kit.hit(bench.player, PairTests.mob(bench), 1D, false).damage();
  }
}
