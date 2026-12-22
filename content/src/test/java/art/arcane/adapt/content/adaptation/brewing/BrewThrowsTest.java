package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The thrower's stance is kept from the launch of a brewed potion until the tick after it lands. */
class BrewThrowsTest extends BrewHooksBase {
  private final BrewThrows.Listener listener = new BrewThrows.Listener();

  private FakeProjectile thrown(ItemRef potion) {
    FakeProjectile projectile = bench.world.add(new FakeProjectile(potion.type(), bench.player.eyeLocation()));
    projectile.setShooter(bench.player);
    projectile.setItem(potion);
    return projectile;
  }

  @Test
  void aBrewedSplashKeepsTheThrowersStanceUntilTheTickAfterItLands() {
    bench.player.setSneaking(true);
    bench.player.inventory().setOffHand(FakeItem.of("shield"));
    FakeProjectile potion = thrown(BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.POISON, 200, 0)));

    listener.on(new ProjectileLaunchEvent(potion));
    BrewThrows.Throw thrown = BrewThrows.at(potion);

    assertThat(thrown).isNotNull();
    assertThat(thrown.thrower()).isSameAs(bench.player);
    assertThat(thrown.sneaking()).isTrue();
    assertThat(thrown.offHand().type()).isEqualTo(FakeItem.of("shield").type());
    listener.on(new ProjectileHitEvent(potion, null, null, null));
    bench.advance(1);
    assertThat(BrewThrows.at(potion)).isNotNull();
    bench.advance(1);
    assertThat(BrewThrows.at(potion)).isNull();
  }

  @Test
  void anUnstampedPotionOrAnOldThrowIsNotKept() {
    ItemRef plain = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 0)).build();
    FakeProjectile unstamped = thrown(plain);
    FakeProjectile stamped = thrown(BrewHookKit.brewed(bench.player, Potions.Type.LINGERING, EffectInstance.of(BrewHookKit.POISON, 200, 0)));

    listener.on(new ProjectileLaunchEvent(unstamped));
    listener.on(new ProjectileLaunchEvent(stamped));
    assertThat(BrewThrows.at(unstamped)).isNull();
    bench.advance((int) BrewThrows.KEEP_TICKS + 1);

    assertThat(BrewThrows.at(stamped)).isNull();
  }
}
