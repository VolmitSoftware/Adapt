package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillRift;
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

/** Blocking leading Rift, third ability: Pearl Bulwark lets the raised shield take a killing hit. */
class PearlBulwarkTest {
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
  void aKillingHitOnARaisedShieldCostsAThirdOfItsDurability() {
    shield.ability(AbilitySlot.THIRD, 1, PearlBulwark.class);
    shield.shield();
    shield.bench.player.setBlocking(true);

    assertThat(lethal().isCancelled()).isTrue();
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(101);
  }

  @Test
  void theTopLevelCostsATenthAndThenWaits() {
    shield.ability(AbilitySlot.THIRD, 3, PearlBulwark.class);
    shield.shield();
    shield.bench.player.setBlocking(true);

    assertThat(lethal().isCancelled()).isTrue();
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(34);
    assertThat(lethal().isCancelled()).isFalse();
  }

  @Test
  void aLoweredShieldOrASurvivableHitIsLeftAlone() {
    shield.ability(AbilitySlot.THIRD, 3, PearlBulwark.class);
    shield.shield();
    assertThat(lethal().isCancelled()).isFalse();

    shield.bench.player.setBlocking(true);
    assertThat(shield.bench.adapt.post(new EntityDamageEvent(shield.bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 2D,
        FinalDamage.IDENTITY)).isCancelled()).isFalse();
  }

  private EntityDamageEvent lethal() {
    return shield.bench.adapt.post(new EntityDamageEvent(shield.bench.player, DamageCause.MAGIC, Id.minecraft("magic"), 100D,
        FinalDamage.IDENTITY));
  }
}
