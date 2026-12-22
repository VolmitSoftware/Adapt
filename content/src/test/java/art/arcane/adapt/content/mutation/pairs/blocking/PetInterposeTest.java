package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillTaming;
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

/** Blocking leading Taming, second ability: Pet Interpose takes part of your pets' hits on your shield. */
class PetInterposeTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "taming", SkillTaming.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aSneakBlockTakesFortyPercentOfAPetsHit() {
    shield.ability(AbilitySlot.SECOND, 1, PetInterpose.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    stance();

    assertThat(hurt(wolf).damage()).isCloseTo(6D, within(0.001D));
    shield.bench.advance(1);
    assertThat(shield.bench.player.inventory().offHand().damage()).isEqualTo(4);
  }

  @Test
  void theTopLevelTakesSeventyPercent() {
    shield.ability(AbilitySlot.SECOND, 3, PetInterpose.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    stance();

    assertThat(hurt(wolf).damage()).isCloseTo(3D, within(0.001D));
  }

  @Test
  void anotherPlayersPetOrAStandingGuardIsNotCovered() {
    shield.ability(AbilitySlot.SECOND, 3, PetInterpose.class);
    ShieldMob wolf = ShieldMob.pet(shield.bench.platform, shield.bench.player, 3.5D, 0.5D);
    shield.shield();
    shield.bench.player.setBlocking(true);
    assertThat(hurt(wolf).damage()).isEqualTo(10D);

    shield.bench.player.setSneaking(true);
    ShieldMob stray = ShieldMob.pet(shield.bench.platform, shield.bench.platform.player("Other", 9D, 61D, 9D), 3.5D, 1.5D);
    assertThat(hurt(stray).damage()).isEqualTo(10D);
  }

  private void stance() {
    shield.shield();
    shield.bench.player.setSneaking(true);
    shield.bench.player.setBlocking(true);
  }

  private EntityDamageEvent hurt(ShieldMob pet) {
    return shield.bench.adapt.post(new EntityDamageEvent(pet, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D, FinalDamage.IDENTITY));
  }
}
