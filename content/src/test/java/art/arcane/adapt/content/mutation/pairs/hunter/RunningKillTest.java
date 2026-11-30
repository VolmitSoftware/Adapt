package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Agility, second ability: Running Kill rewards kills at Slipstream's top speed. */
class RunningKillTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "agility", SkillAgility.class);
    hunter.mutateOnly();
    hunter.bench.upgrade("hunter", StalkersTrail.class, 1);
    hunter.bench.upgrade("agility", Slipstream.class, 1);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aRunningKillRollsTrophies() {
    hunter.relearn(AbilitySlot.SECOND, 1);

    assertThat(rewarded(1)).isPositive();
  }

  @Test
  void theTopLevelAddsRunningTrophiesToo() {
    hunter.relearn(AbilitySlot.SECOND, 3);

    assertThat(rewarded(3)).isPositive();
  }

  @Test
  void aStandingKillRollsNothing() {
    hunter.relearn(AbilitySlot.SECOND, 3);

    for (int i = 0; i < 30; i++) {
      hunter.kill(hunter.mob("cow", 0.5D, 2.5D));
    }

    assertThat(hunter.count("leather") + hunter.count("feather") + hunter.count("rabbit_foot")).isZero();
  }

  private int rewarded(int level) {
    RunningKill running = hunter.bench.handler("hunter", "agility", AbilitySlot.SECOND, RunningKill.class);
    int dropped = 0;
    for (int i = 0; i < 30; i++) {
      HunterMob cow = hunter.mob("cow", 0.5D, 2.5D);
      EntityDeathEvent death = new EntityDeathEvent(cow, hunter.bench.player, hunter.bench.player, hunter.bench.player,
          DamageCause.ENTITY_ATTACK, List.<ItemRef>of(), 0);
      dropped += running.reward(death, hunter.bench.player, level) ? 1 : 0;
    }
    return dropped;
  }
}
