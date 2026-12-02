package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.stealth.StealthShadowDecoy;
import art.arcane.adapt.content.adaptation.stealth.upgraded.PhantomDecoy;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.content.skill.SkillStealth;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Stealth leading Golemancy, first ability: Golem Double wraps your golem instead of leaving a decoy. */
class GolemDoubleTest {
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
  void aDecoyWrapsYourGolemWhichDrawsYourHuntersAndTakesLessDamage() {
    bench.ability("stealth", "golemancy", AbilitySlot.FIRST, 1);
    assertThat(bench.handler("stealth", "golemancy", AbilitySlot.FIRST, GolemDouble.class)).isNotNull();
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(4D);
      StealthPairMob hunter = PairTests.mob(bench);
      hunter.setTarget(bench.player);

      FakeLiving decoy = PairTests.decoy(bench);

      assertThat(hunter.target()).isSameAs(golem.entity());
      assertThat(decoy.isValid()).isFalse();
      EntityDamageEvent hit = PairTests.strike(bench, hunter, golem.entity(), 8D);
      assertThat(hit.damage()).isEqualTo(6D);
    }
  }

  @Test
  void withNoGolemNearTheDecoyStands() {
    bench.ability("stealth", "golemancy", AbilitySlot.FIRST, 3);
    try (PairGolems golems = new PairGolems(bench)) {
      golems.golem(30D);

      FakeLiving decoy = PairTests.decoy(bench);

      assertThat(decoy.isValid()).isTrue();
    }
  }

  @Test
  void aGolemWhoseCountdownIsDroppedIsNotSparedForever() {
    bench.ability("stealth", "golemancy", AbilitySlot.FIRST, 1);
    try (PairGolems golems = new PairGolems(bench)) {
      GolemHandle golem = golems.golem(4D);
      StealthPairMob hunter = PairTests.mob(bench);
      hunter.setTarget(bench.player);
      PhantomDecoy phantom = bench.upgrade("stealth", PhantomDecoy.class, 1);
      StealthShadowDecoy.of(bench.registry.getSkill("stealth")).spawnDecoy(phantom, bench.player,
          phantom.getDecoyTicks(1), 12D, (PlayerRef owner) -> {
          });
      bench.platform.scheduler().setRejectEntityTasks(true);
      try {
        bench.adapt.post(new PlayerToggleSneakEvent(bench.player, true));
      } finally {
        bench.platform.scheduler().setRejectEntityTasks(false);
      }
      assertThat(hunter.target()).as("wrapped").isSameAs(golem.entity());

      EntityDamageEvent hit = PairTests.strike(bench, hunter, golem.entity(), 8D);

      assertThat(hit.damage()).isEqualTo(8D);
    }
  }
}
