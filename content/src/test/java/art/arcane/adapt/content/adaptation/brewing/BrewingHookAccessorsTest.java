package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.input.VanillaAction;
import art.arcane.adapt.content.adaptation.brewing.upgraded.WitchsShelf;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Brew level caps, bound potions, the Lingering Brew multiplier, Volatile Mix spread and the guard draught binding. */
class BrewingHookAccessorsTest extends BrewHooksBase {
  @Test
  void maxBrewedLevelReadsVanillaAndAdaptationBrews() {
    assertThat(BrewingBrews.maxBrewedLevel(BrewHookKit.SPEED)).isGreaterThanOrEqualTo(1);
    assertThat(BrewingBrews.maxBrewedLevel(Id.minecraft("haste"))).isGreaterThanOrEqualTo(0);
    assertThat(BrewingBrews.maxBrewedLevel(Id.adapt("never_brewed"))).isEqualTo(-1);
  }

  @Test
  void aBoundPotionKeepsItsExtraLevelOnlyForItsBrewerAndPets() {
    ItemRef potion = BrewHookKit.brewed(bench.player, Potions.Type.REGULAR, EffectInstance.of(BrewHookKit.SPEED, 600, 4));
    BrewerBoundPotions.bind(potion, bench.player.uuid());
    BrewerBoundPotions.Listener listener = new BrewerBoundPotions.Listener();
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    FakeLiving wolf = BrewHookKit.pet(bench, 2.5D);

    assertThat(BrewerBoundPotions.boundTo(potion)).isEqualTo(bench.player.uuid());
    listener.on(new PlayerItemConsumeEvent(bench.player, potion, Hand.MAIN_HAND, null));
    EntityPotionEffectEvent own = added(wolf);
    EntityPotionEffectEvent other = added(zombie);
    bench.advance(1);
    EntityPotionEffectEvent later = added(zombie);

    assertThat(own.isCancelled()).isFalse();
    assertThat(other.isCancelled()).isTrue();
    assertThat(zombie.effect(BrewHookKit.SPEED).amplifier()).isEqualTo(BrewingBrews.maxBrewedLevel(BrewHookKit.SPEED));
    assertThat(later.isCancelled()).isFalse();
  }

  private EntityPotionEffectEvent added(FakeLiving target) {
    EntityPotionEffectEvent e = new EntityPotionEffectEvent(target, BrewHookKit.SPEED, null,
        EffectInstance.of(BrewHookKit.SPEED, 600, 4), EntityPotionEffectEvent.Action.ADDED,
        EntityPotionEffectEvent.Cause.POTION_DRINK);
    BrewerBoundPotions.clamp(e);
    return e;
  }

  @Test
  void durationMultiplierIsOneWithoutLingeringBrewAndGrowsWithIt() {
    assertThat(BrewingLingering.durationMultiplier(bench.player)).isEqualTo(1D);
    BrewingLingering lingering = (BrewingLingering) bench.registry.getSkill("brewing").getAdaptations().stream()
        .filter(BrewingLingering.class::isInstance).findFirst().orElseThrow();
    bench.profile.getData().getSkillLine("brewing").setAdaptation(lingering, 2);

    assertThat(BrewingLingering.durationMultiplier(bench.player))
        .isEqualTo(lingering.getPercentBoost(lingering.getLevelPercent(2)));
  }

  @Test
  void volatileSpreadGivesTheBrewersEffectsToNearbyHostilesOneHandOffFurther() {
    FakeLiving carrier = BrewHookKit.zombie(bench, 3.5D);
    FakeLiving near = BrewHookKit.zombie(bench, 5.5D);
    FakeLiving far = BrewHookKit.zombie(bench, 20.5D);
    FakeLiving wolf = BrewHookKit.pet(bench, 4.5D);
    carrier.addEffect(EffectInstance.of(BrewHookKit.POISON, 200, 1));
    carrier.addEffect(EffectInstance.of(BrewHookKit.SLOWNESS, 200, 0));
    EffectOwners.record(carrier, BrewHookKit.POISON, bench.player.uuid(), 0);

    int reached = BrewingMixer.volatileSpread(bench.player, carrier, 4D);

    assertThat(reached).isEqualTo(1);
    assertThat(near.effect(BrewHookKit.POISON)).isEqualTo(EffectInstance.of(BrewHookKit.POISON, 200, 1));
    assertThat(near.effect(BrewHookKit.SLOWNESS)).isNull();
    assertThat(EffectOwners.chain(near, BrewHookKit.POISON)).isEqualTo(1);
    assertThat(far.effect(BrewHookKit.POISON)).isNull();
    assertThat(wolf.effect(BrewHookKit.POISON)).isNull();
    assertThat(WitchsShelf.hostile(near)).isTrue();
  }

  @Test
  void theGuardDraughtBindsSwapHands() {
    assertThat(BrewingDeclarations.BIND_GUARD_DRAUGHT.id()).isEqualTo(Id.adapt("brewing/guard_draught"));
    assertThat(BrewingDeclarations.BIND_GUARD_DRAUGHT.follows()).isEqualTo(VanillaAction.SWAP_HANDS);
  }
}
