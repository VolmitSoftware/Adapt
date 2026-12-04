package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillAgility;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Agility, third ability: Rush to Cover dashes you to an ally ahead. */
class RushToCoverTest {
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
  void sneakingWhileBlockingTowardAnAllyDashesToThem() {
    shield.ability(AbilitySlot.THIRD, 1, RushToCover.class);
    shield.bench.platform.player("Ally", 0.5D, 61D, 5.5D);
    blocking();

    sneak();

    assertThat(shield.bench.player.velocity().z()).isGreaterThan(0.9D);
  }

  @Test
  void theTopLevelReachesTwelveBlocksAndARunningStartGoesFaster() {
    shield.ability(AbilitySlot.THIRD, 3, RushToCover.class);
    shield.bench.platform.player("Ally", 0.5D, 61D, 11.5D);
    blocking();
    shield.bench.player.setSprinting(true);

    sneak();

    assertThat(shield.bench.player.velocity().z()).isGreaterThan(2.2D);
  }

  @Test
  void anAllyBesideYouOrOutOfReachIsNotRushed() {
    shield.ability(AbilitySlot.THIRD, 1, RushToCover.class);
    shield.bench.platform.player("Side", 5.5D, 61D, 0.5D);
    shield.bench.platform.player("Far", 0.5D, 61D, 9.5D);
    blocking();

    sneak();

    assertThat(shield.bench.player.velocity().lengthSquared()).isZero();
  }

  @Test
  void aWoundedAllyBesideYouIsCoveredWithInterpose() {
    shield.ability(AbilitySlot.THIRD, 1, RushToCover.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 2.5D, 61D, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    shield.guard();

    EntityDamageByEntityEvent hit = shield.hitAlly(ally, shield.zombie(3.5D, 1.5D), 10D);

    assertThat(hit.damage()).isCloseTo(6D, within(0.001D));
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private void sneak() {
    shield.bench.player.setSneaking(true);
    shield.bench.adapt.post(new PlayerToggleSneakEvent(shield.bench.player, true));
  }
}
