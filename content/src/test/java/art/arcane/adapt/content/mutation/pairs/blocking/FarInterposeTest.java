package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Rift, second ability: Far Interpose covers allies you can see from farther away. */
class FarInterposeTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "rift", SkillRift.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void anAllyNineBlocksAwayIsCoveredAtTheFirstLevel() {
    shield.ability(AbilitySlot.SECOND, 1, FarInterpose.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 9.5D, 61D, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    shield.guard();

    EntityDamageByEntityEvent hit = shield.hitAlly(ally, shield.zombie(10.5D, 1.5D), 10D);

    assertThat(hit.damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void theTopLevelReachesEighteenBlocksButNotPastWalls() {
    shield.ability(AbilitySlot.SECOND, 3, FarInterpose.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 17.5D, 61D, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    shield.guard();
    assertThat(shield.hitAlly(ally, shield.zombie(18.5D, 1.5D), 10D).damage()).isCloseTo(6D, within(0.001D));

    shield.bench.player.setLineOfSight(false);

    assertThat(shield.hitAlly(ally, shield.zombie(18.5D, 1.5D), 10D).damage()).isCloseTo(10D, within(0.001D));
  }

  @Test
  void beyondTheReachNothingIsCovered() {
    shield.ability(AbilitySlot.SECOND, 1, FarInterpose.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 14.5D, 61D, 0.5D);
    ally.setHealth(ally.maxHealth() * 0.2D);
    shield.guard();

    assertThat(shield.hitAlly(ally, shield.zombie(15.5D, 1.5D), 10D).damage()).isCloseTo(10D, within(0.001D));
  }
}
