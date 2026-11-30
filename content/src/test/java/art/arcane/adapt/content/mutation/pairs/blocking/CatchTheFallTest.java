package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.skill.SkillKinetics;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakePlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Blocking leading Kinetics, third ability: Catch the Fall takes part of an ally landing on your shield. */
class CatchTheFallTest {
  @TempDir
  Path data;

  private ShieldBench shield;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "kinetics", SkillKinetics.class);
  }

  @AfterEach
  void stop() {
    shield.close();
  }

  @Test
  void aBlockingGuardTakesAThirdOfANearbyFall() {
    shield.ability(AbilitySlot.THIRD, 1, CatchTheFall.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 3.5D, 61D, 0.5D);
    blocking();

    assertThat(fall(ally).damage()).isCloseTo(7D, within(0.001D));
  }

  @Test
  void theTopLevelTakesMostOfItFromEightBlocks() {
    shield.ability(AbilitySlot.THIRD, 3, CatchTheFall.class);
    FakePlayer ally = shield.bench.platform.player("Ally", 7.5D, 61D, 0.5D);
    blocking();

    assertThat(fall(ally).damage()).isCloseTo(3D, within(0.001D));
  }

  @Test
  void aFarAllyOrALoweredShieldIsNotCaught() {
    shield.ability(AbilitySlot.THIRD, 1, CatchTheFall.class);
    FakePlayer far = shield.bench.platform.player("Far", 6.5D, 61D, 0.5D);
    blocking();
    assertThat(fall(far).damage()).isEqualTo(10D);

    FakePlayer near = shield.bench.platform.player("Near", 2.5D, 61D, 0.5D);
    shield.bench.player.setBlocking(false);
    assertThat(fall(near).damage()).isEqualTo(10D);
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private EntityDamageEvent fall(FakePlayer ally) {
    return shield.bench.adapt.post(new EntityDamageEvent(ally, DamageCause.FALL, Id.minecraft("fall"), 10D, FinalDamage.IDENTITY));
  }
}
