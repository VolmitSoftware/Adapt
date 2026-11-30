package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillNether;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Nether, second ability: Ash Stance softens fire in Bastion Stance. */
class AshStanceTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "nether", SkillNether.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void fireHurtsLessInTheStance() {
    shield.ability(AbilitySlot.SECOND, 1, AshStance.class);
    stance();

    assertThat(burn(DamageCause.FIRE).damage()).isCloseTo(7D, within(0.001D));
  }

  @Test
  void theTopLevelCutsMoreAndBurnsOutSooner() {
    shield.ability(AbilitySlot.SECOND, 3, AshStance.class);
    stance();
    shield.bench.player.setFireTicks(100);

    assertThat(burn(DamageCause.FIRE_TICK).damage()).isCloseTo(4D, within(0.001D));
    assertThat(shield.bench.player.fireTicks()).isEqualTo(80);
  }

  @Test
  void outsideTheStanceFireHurtsInFull() {
    shield.ability(AbilitySlot.SECOND, 3, AshStance.class);
    shield.shield();

    assertThat(burn(DamageCause.LAVA).damage()).isEqualTo(10D);
  }

  private void stance() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }

  private EntityDamageEvent burn(DamageCause cause) {
    return shield.bench.adapt.post(new EntityDamageEvent(shield.bench.player, cause, Id.minecraft("in_fire"), 10D, FinalDamage.IDENTITY));
  }
}
