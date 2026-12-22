package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewStamp;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.AreaEffectCloudApplyEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.LingeringPotionSplashEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeEntity;
import art.arcane.adapt.testkit.FakeLiving;
import art.arcane.adapt.testkit.FakeProjectile;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Which creatures a player's own splash, cloud or dose reached. */
class BrewHitsTest extends BrewHooksBase {
  @Test
  void harmfulHitsOfAStampedSplashSkipTheThrowerAndOwnPets() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    FakeLiving wolf = BrewHookKit.pet(bench, 2.5D);
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.POISON, 200, 0));

    PotionSplashEvent splash = BrewHookKit.splash(bench, potion, zombie.location(), zombie, wolf, bench.player);

    assertThat(BrewHits.harmfulHits(BrewHookKit.gate(), splash)).containsExactly(zombie);
  }

  @Test
  void anUnstampedOrHarmlessSplashHasNoHarmfulHits() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    ItemRef plain = Potions.of(Potions.Type.SPLASH).addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 0)).build();
    ItemRef helpful = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.SPEED, 200, 0));

    assertThat(BrewHits.harmfulHits(BrewHookKit.gate(), BrewHookKit.splash(bench, plain, zombie.location(), zombie))).isEmpty();
    assertThat(BrewHits.harmfulHits(BrewHookKit.gate(), BrewHookKit.splash(bench, helpful, zombie.location(), zombie))).isEmpty();
  }

  @Test
  void aStampedCloudRoundListsItsHarmfulTargetsAndTheListenerRecordsTheHit() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    FakeEntity cloud = bench.world.add(new FakeEntity(Id.minecraft("area_effect_cloud"), zombie.location()));
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.LINGERING, EffectInstance.of(BrewHookKit.POISON, 200, 0));
    new BrewStamp().on(new LingeringPotionSplashEvent(new FakeProjectile(potion.type(), zombie.location()), potion, cloud));
    AreaEffectCloudApplyEvent round = new AreaEffectCloudApplyEvent(cloud, bench.player, null,
        List.of(EffectInstance.of(BrewHookKit.POISON, 200, 0)), List.<LivingRef>of(zombie, bench.player));

    assertThat(BrewHits.harmfulHits(BrewHookKit.gate(), round)).containsExactly(zombie);
    new BrewHits.Listener().on(round);
    BrewHits.Hit hit = BrewHits.lastHit(zombie, bench.player.uuid());
    assertThat(hit).isNotNull();
    assertThat(hit.harmfulUntil()).containsKey(BrewHookKit.POISON);
  }

  @Test
  void aSplashHitIsRememberedUntilItsEffectsEndAndForgottenOnDeath() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.SPLASH, EffectInstance.of(BrewHookKit.POISON, 1_000, 0));
    BrewHits.Listener listener = new BrewHits.Listener();

    listener.on(BrewHookKit.splash(bench, potion, zombie.location(), zombie));
    bench.advance((int) BrewHits.MEMORY_TICKS + 10);

    assertThat(BrewHits.lastHit(zombie, bench.player.uuid())).isNotNull();
    listener.on(new EntityDeathEvent(zombie, bench.player, null, null, null, new ArrayList<>(), 0));
    assertThat(BrewHits.lastHit(zombie, bench.player.uuid())).isNull();
  }

  @Test
  void recordKeepsOnlyHarmfulLastingEffects() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);

    BrewHits.record(bench.player, zombie, List.of(EffectInstance.of(BrewHookKit.SPEED, 100, 0),
        EffectInstance.of(BrewHookKit.WITHER, 100, 0)));

    assertThat(BrewHits.lastHit(zombie, bench.player.uuid()).harmfulUntil()).containsOnlyKeys(BrewHookKit.WITHER);
  }
}
