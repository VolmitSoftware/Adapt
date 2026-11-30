package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.upgraded.DeathMark;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.event.entity.EntityTargetEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Golemancy, third ability: Flanking Assassin opens Death Mark on mobs fighting your golem. */
class FlankingAssassinTest {
  @TempDir
  Path data;

  private SignatureBench bench;

  @BeforeEach
  void start() {
    bench = new SignatureBench(data, List.of(SkillStealth.class, SkillGolemancy.class));
  }

  @AfterEach
  void stop() {
    bench.close();
  }

  @Test
  void aMobFightingYourGolemIsKilledByDeathMarkThoughItCanSeeYou() {
    bench.ability("stealth", "golemancy", AbilitySlot.THIRD, 1);
    FlankingAssassin flank = bench.handler("stealth", "golemancy", AbilitySlot.THIRD, FlankingAssassin.class);
    flank.getConfig().unawareMillisByLevel = new long[]{0L, 0L, 0L};
    bench.upgrade("stealth", DeathMark.class, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(4D);
      StealthPairMob mob = engaged(golem);

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(20D);
    }
  }

  @Test
  void aMobThatJustTurnedOnTheGolemStillWatchesYou() {
    bench.ability("stealth", "golemancy", AbilitySlot.THIRD, 1);
    bench.upgrade("stealth", DeathMark.class, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      StealthPairMob mob = engaged(golems.golem(4D));

      assertThat(bench.kit.hit(bench.player, mob, 4D, false).damage()).isEqualTo(4D);
    }
  }

  private StealthPairMob engaged(GolemHandle golem) {
    StealthPairMob mob = PairTests.mob(bench);
    mob.setHealth(20D);
    mob.setTarget(golem.entity());
    bench.adapt.post(new EntityTargetEvent(mob, golem.entity(), EntityTargetEvent.Reason.TARGET_ATTACKED_ENTITY));
    return mob;
  }
}
