package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Who applied each harmful effect on a creature, until the effect ends. */
class EffectOwnersTest extends BrewHooksBase {
  @Test
  void anOwnSplashRecordsItsThrowerAsOwnerOfEachHarmfulEffect() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    zombie.addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 0));
    zombie.addEffect(EffectInstance.of(BrewHookKit.SPEED, 200, 0));

    new EffectOwners.Listener().on(BrewHookKit.splash(bench, Potions.of(Potions.Type.SPLASH)
        .addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 0)).addEffect(EffectInstance.of(BrewHookKit.SPEED, 200, 0)).build(),
        zombie.location(), zombie));

    assertThat(EffectOwners.owner(zombie, BrewHookKit.POISON)).isEqualTo(bench.player.uuid());
    assertThat(EffectOwners.chain(zombie, BrewHookKit.POISON)).isZero();
    assertThat(EffectOwners.owner(zombie, BrewHookKit.SPEED)).isNull();
  }

  @Test
  void aRecordedOwnerIsDroppedWhenTheEffectEnds() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    UUID owner = UUID.randomUUID();
    zombie.addEffect(EffectInstance.of(BrewHookKit.WITHER, 200, 0));
    EffectOwners.record(zombie, BrewHookKit.WITHER, owner, 2);

    assertThat(EffectOwners.chain(zombie, BrewHookKit.WITHER)).isEqualTo(2);
    new EffectOwners.Listener().on(new EntityPotionEffectEvent(zombie, BrewHookKit.WITHER, null, null,
        EntityPotionEffectEvent.Action.REMOVED, EntityPotionEffectEvent.Cause.EXPIRATION));
    assertThat(EffectOwners.owner(zombie, BrewHookKit.WITHER)).isNull();

    EffectOwners.record(zombie, BrewHookKit.WITHER, owner, 0);
    zombie.removeEffect(BrewHookKit.WITHER);
    assertThat(EffectOwners.owner(zombie, BrewHookKit.WITHER)).isNull();
  }
}
