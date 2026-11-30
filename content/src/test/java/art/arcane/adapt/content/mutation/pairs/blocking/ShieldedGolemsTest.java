package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.mutation.AbilitySlot;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemState;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.skill.SkillGolemancy;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Blocking leading Golemancy, second ability: Shielded Golems takes part of your golems' hits on your shield. */
class ShieldedGolemsTest {
  @TempDir
  Path data;

  private ShieldBench shield;
  private MockedStatic<GolemancyRuntime> runtime;

  @BeforeEach
  void start() {
    shield = new ShieldBench(data, "golemancy", SkillGolemancy.class);
    runtime = mockStatic(GolemancyRuntime.class, CALLS_REAL_METHODS);
    runtime.when(() -> GolemancyRuntime.handle(any(EntityRef.class))).thenReturn(Optional.empty());
  }

  @AfterEach
  void stop() {
    runtime.close();
    shield.close();
  }

  @Test
  void aBlockingOwnerTakesAFifthOfTheirGolemsHit() {
    shield.ability(AbilitySlot.SECOND, 1, ShieldedGolems.class);
    ShieldMob golem = bound(4.5D);
    blocking();

    assertThat(hurt(golem).damage()).isCloseTo(8D, within(0.001D));
  }

  @Test
  void theTopLevelTakesMoreFromFartherAway() {
    shield.ability(AbilitySlot.SECOND, 3, ShieldedGolems.class);
    ShieldMob golem = bound(9.5D);
    blocking();

    assertThat(hurt(golem).damage()).isCloseTo(6D, within(0.001D));
  }

  @Test
  void anUnboundGolemOrALoweredShieldIsNotCovered() {
    shield.ability(AbilitySlot.SECOND, 3, ShieldedGolems.class);
    ShieldMob stray = ShieldMob.golem(shield.bench.platform, 3.5D, 0.5D);
    blocking();
    assertThat(hurt(stray).damage()).isEqualTo(10D);

    ShieldMob golem = bound(3.5D);
    shield.bench.player.setBlocking(false);
    assertThat(hurt(golem).damage()).isEqualTo(10D);
  }

  private ShieldMob bound(double x) {
    ShieldMob golem = ShieldMob.golem(shield.bench.platform, x, 0.5D);
    GolemHandle handle = mock(GolemHandle.class);
    when(handle.owner()).thenReturn(shield.bench.player.uuid());
    when(handle.entity()).thenReturn(golem);
    when(handle.state()).thenReturn(mock(GolemState.class));
    runtime.when(() -> GolemancyRuntime.handle(golem)).thenReturn(Optional.of(handle));
    return golem;
  }

  private void blocking() {
    shield.shield();
    shield.bench.player.setBlocking(true);
  }

  private EntityDamageEvent hurt(ShieldMob golem) {
    return shield.bench.adapt.post(new EntityDamageEvent(golem, DamageCause.ENTITY_ATTACK, Id.minecraft("mob_attack"), 10D,
        FinalDamage.IDENTITY));
  }
}
