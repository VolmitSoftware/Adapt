package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.content.skill.SkillStealth;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Agility, third ability: Pounce Strike executes past the health cap after an air dash. */
class PounceStrikeTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillAgility.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void anUnseenHitRightAfterAnAirDashKillsAMobAboveDeathMarksCap() {
    bench.ability("stealth", "agility", AbilitySlot.THIRD, 1);
    assertThat(bench.handler("stealth", "agility", AbilitySlot.THIRD, PounceStrike.class)).isNotNull();
    bench.upgrade("stealth", DeathMark.class, 1);
    PairTests.unseen(bench);
    StealthPairMob mob = brute(50D);

    dash();

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isGreaterThanOrEqualTo(mob.health());
  }

  @Test
  void withoutADashTheHitIsAnOrdinaryOne() {
    bench.ability("stealth", "agility", AbilitySlot.THIRD, 3);
    bench.upgrade("stealth", DeathMark.class, 1);
    PairTests.unseen(bench);
    StealthPairMob mob = brute(50D);

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isLessThan(mob.health());
  }

  @Test
  void aMobPastTheRaisedCapIsNotKilled() {
    bench.ability("stealth", "agility", AbilitySlot.THIRD, 1);
    bench.upgrade("stealth", DeathMark.class, 1);
    PairTests.unseen(bench);
    StealthPairMob mob = brute(90D);

    dash();

    assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isLessThan(mob.health());
  }

  private StealthPairMob brute(double health) {
    StealthPairMob mob = PairTests.mob(bench);
    mob.setAttributeBase(Attributes.MAX_HEALTH, health);
    mob.setHealth(health);
    return mob;
  }

  private void dash() {
    bench.player.setOnGround(false);
    PairTests.move(bench, 0.8D);
    bench.player.moveTo(bench.player.location().add(-0.8D, 0D, 0D));
  }
}
