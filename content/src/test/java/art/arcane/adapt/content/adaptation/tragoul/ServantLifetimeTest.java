package art.arcane.adapt.content.adaptation.tragoul;

import art.arcane.adapt.EngineTestBase;
import art.arcane.adapt.content.minion.ServantPack;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.TestContent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

class ServantLifetimeTest extends EngineTestBase {
  @Test
  void lifetimePastTheCeilingBecomesDamageInsteadOfTime() {
    ServantLifetime capped = ServantLifetime.of(5000, false, 2400, 0.015D);
    assertThat(capped.ticks()).isEqualTo(2400);
    assertThat(capped.damageBonus()).isCloseTo(0.195D, within(1.0e-9D));

    ServantLifetime under = ServantLifetime.of(1600, false, 2400, 0.015D);
    assertThat(under.ticks()).isEqualTo(1600);
    assertThat(under.damageBonus()).isZero();

    assertThat(ServantLifetime.of(5000, false, 2400, 0D).damageBonus()).isZero();
    assertThat(ServantLifetime.of(5000, false, 2400, Double.NaN).damageBonus()).isZero();
  }

  @Test
  void aPermanentServantNeverExpiresAndATimedOneExpiresAfterItsTicks() {
    assertThat(new ServantLifetime(0, true, 0D).expiresAt(1_000L)).isEqualTo(ServantPack.NEVER_EXPIRES);
    assertThat(new ServantLifetime(200, false, 0D).expiresAt(1_000L)).isEqualTo(11_000L);
  }

  @Test
  void levelsOneAndTwoAreTimedLevelThreeIsPermanentAndLaterLevelsTradeTimeForDamage() throws ReflectiveOperationException {
    lenient().when(core.getPlatform().host().registries()).thenReturn(mock(RegistryLookup.class));
    TragoulSkeletalServant servant = TestContent.adaptation(Id.adapt("tragoul"), TragoulSkeletalServant::new);

    assertLifetime(servant, 1, 800, false, 0D);
    assertLifetime(servant, 2, 1600, false, 0D);
    assertLifetime(servant, 3, 2400, true, 0D);
    assertLifetime(servant, 4, 2400, true, 0.06D);
    assertLifetime(servant, 5, 2400, true, 0.12D);
  }

  @Test
  void golemancyLifetimePastTheCeilingAlsoBecomesDamage() throws ReflectiveOperationException {
    lenient().when(core.getPlatform().host().registries()).thenReturn(mock(RegistryLookup.class));
    TragoulSkeletalServant servant = TestContent.adaptation(Id.adapt("tragoul"), TragoulSkeletalServant::new);

    int boosted = (int) Math.round(servant.getDurationTicks(5) * TragoulSkeletalServant.golemancyDurationMultiplier(50, 0.01D, 0.5D));
    ServantLifetime lifetime = servant.lifetime(5, boosted);

    assertThat(lifetime.permanent()).isTrue();
    assertThat(lifetime.damageBonus()).isCloseTo(0.27D, within(1.0e-9D));
    assertThat(servant.lifetime(2, (int) Math.round(servant.getDurationTicks(2) * 1.5D)).ticks()).isEqualTo(2400);
  }

  private static void assertLifetime(TragoulSkeletalServant servant, int level, int ticks, boolean permanent, double bonus) {
    ServantLifetime lifetime = servant.lifetime(level, servant.getDurationTicks(level));
    assertThat(lifetime.ticks()).as("ticks at level %d", level).isEqualTo(ticks);
    assertThat(lifetime.permanent()).as("permanent at level %d", level).isEqualTo(permanent);
    assertThat(lifetime.damageBonus()).as("bonus at level %d", level).isCloseTo(bonus, within(1.0e-9D));
  }
}
