package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.adaptation.discovery.upgraded.Omniscience;
import art.arcane.adapt.content.skill.SkillDiscovery;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Hunter leading Discovery, third ability: Snare Alarm reads out what a snare caught. */
class SnareAlarmTest {
  @TempDir
  Path data;

  private HunterBench hunter;

  @BeforeEach
  void start() {
    hunter = new HunterBench(data, "discovery", SkillDiscovery.class);
  }

  @AfterEach
  void stop() {
    hunter.close();
  }

  @Test
  void aCatchIsReadOutAndKeepsBeingShown() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);
    FakeLiving zombie = hunter.zombie(0.5D, 30.5D);

    caught(zombie);
    int shown = hunter.bench.player.actionBars().size();
    hunter.tick(AbilitySlot.THIRD);

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie").contains("30"));
    assertThat(hunter.bench.player.actionBars().size()).isGreaterThan(shown);
  }

  @Test
  void theTopLevelReachesAFarCatch() {
    hunter.learn(AbilitySlot.THIRD, 3);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);

    caught(hunter.zombie(0.5D, 100.5D));

    assertThat(hunter.bench.player.actionBars()).anySatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  @Test
  void aFarCatchAtTheFirstLevelIsNotShown() {
    hunter.learn(AbilitySlot.THIRD, 1);
    hunter.bench.upgrade("discovery", Omniscience.class, 1);

    caught(hunter.zombie(0.5D, 100.5D));

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  @Test
  void withoutOmniscienceNothingIsShown() {
    hunter.learn(AbilitySlot.THIRD, 3);

    caught(hunter.zombie(0.5D, 10.5D));

    assertThat(hunter.bench.player.actionBars()).noneSatisfy((String bar) -> assertThat(bar).contains("Zombie"));
  }

  private void caught(LivingRef mob) {
    hunter.snared(mob);
  }
}
