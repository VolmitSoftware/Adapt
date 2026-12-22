package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Kills by poison, wither, fire or bleeding are credited to whoever applied them. */
class EffectCreditTest extends BrewHooksBase {
  @Test
  void aMarkCreditsItsOwnerUntilItRunsOut() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    UUID owner = UUID.randomUUID();

    EffectCredit.mark(zombie, EffectCredit.FIRE, owner, AdaptApi.clock().millis() + 60_000L);
    EffectCredit.mark(zombie, EffectCredit.BLEED, owner, AdaptApi.clock().millis() - 1L);

    assertThat(EffectCredit.owner(zombie, DamageCause.FIRE_TICK)).isEqualTo(owner);
    assertThat(EffectCredit.owner(zombie, DamageCause.MAGIC)).isNull();
    assertThat(EffectCredit.owner(zombie, DamageCause.FALL)).isNull();
  }

  @Test
  void poisonFallsBackToTheEffectOwner() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    UUID owner = UUID.randomUUID();
    zombie.addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 0));
    EffectOwners.record(zombie, BrewHookKit.POISON, owner, 0);

    assertThat(EffectCredit.owner(zombie, DamageCause.POISON)).isEqualTo(owner);
    assertThat(EffectCredit.owner(zombie, DamageCause.WITHER)).isNull();
  }
}
