package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillChronos;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Chronos, third ability: Familiar Blows blunts attackers you have seen in the stance. */
class FamiliarBlowsTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "chronos", SkillChronos.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aSecondHitFromTheSameAttackerDealsFivePercentLess() {
    shield.ability(AbilitySlot.THIRD, 1, FamiliarBlows.class);
    FakeLiving attacker = stance();
    double full = through(shield.zombie(1.5D, 2.5D)).damage();
    shield.blocked(attacker, 4D);

    assertThat(through(attacker).damage()).isCloseTo(full * 0.95D, within(0.001D));
  }

  @Test
  void theTopLevelCutsMoreWithEveryRememberedHit() {
    shield.ability(AbilitySlot.THIRD, 3, FamiliarBlows.class);
    FakeLiving attacker = stance();
    double full = through(shield.zombie(1.5D, 2.5D)).damage();
    shield.blocked(attacker, 4D);
    shield.blocked(attacker, 4D);

    assertThat(through(attacker).damage()).isCloseTo(full * 0.7D, within(0.001D));
  }

  @Test
  void aNewAttackerHitsInFull() {
    shield.ability(AbilitySlot.THIRD, 3, FamiliarBlows.class);
    FakeLiving attacker = stance();
    double full = through(shield.zombie(1.5D, 2.5D)).damage();
    shield.blocked(attacker, 4D);

    assertThat(through(shield.zombie(2.5D, 2.5D)).damage()).isCloseTo(full, within(0.001D));
  }

  private FakeLiving stance() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
    through(shield.zombie(3.5D, 2.5D));
    return shield.zombie(0.5D, 2.5D);
  }

  private EntityDamageByEntityEvent through(FakeLiving attacker) {
    return shield.bench.adapt.post(new EntityDamageByEntityEvent(shield.bench.player, attacker, attacker, DamageCause.ENTITY_ATTACK,
        Id.minecraft("mob_attack"), 10D, false, FinalDamage.IDENTITY));
  }
}
