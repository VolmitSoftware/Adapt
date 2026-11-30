package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Agility, first ability: Shield Hop springs you back from a blocked hit. */
class ShieldHopTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "agility", SkillAgility.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockedHitSpringsYouBackThreeBlocks() {
    shield.ability(AbilitySlot.FIRST, 1, ShieldHop.class);
    FakeLiving attacker = shield.zombie(0.5D, 2.5D);

    shield.blocked(attacker, 3D);
    shield.bench.advance(1);

    assertThat(shield.bench.player.velocity().z()).isCloseTo(-0.54D, within(0.001D));
  }

  @Test
  void sprintingSoonAfterTheTopLevelHopStartsAtFullSpeed() {
    shield.ability(AbilitySlot.FIRST, 3, ShieldHop.class);
    shield.blocked(shield.zombie(0.5D, 2.5D), 3D);
    shield.bench.advance(1);
    assertThat(shield.bench.player.velocity().z()).isCloseTo(-0.9D, within(0.001D));

    shield.bench.adapt.post(new PlayerToggleSprintEvent(shield.bench.player, true));

    assertThat(shield.bench.player.hasEffect(Id.minecraft("speed"))).isTrue();
  }

  @Test
  void anUnblockedHitDoesNotHop() {
    shield.ability(AbilitySlot.FIRST, 3, ShieldHop.class);

    shield.struck(shield.zombie(0.5D, 2.5D), 3D);
    shield.bench.advance(1);
    shield.bench.adapt.post(new PlayerToggleSprintEvent(shield.bench.player, true));

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
    assertThat(shield.bench.player.hasEffect(Id.minecraft("speed"))).isFalse();
  }
}
