package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewStamp;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Own running brews can be raised, shortened or refilled, and the drunk ledger follows. */
class BrewHoldTest extends BrewHooksBase {
  private void drinkOwn(EffectInstance effect) {
    new BrewStamp().on(new PlayerItemConsumeEvent(bench.player,
        BrewHookKit.brewed(bench.player, Potions.Type.REGULAR, effect), Hand.MAIN_HAND, null));
    bench.player.addEffect(effect);
  }

  @Test
  void retimeReplacesAnOwnBrewAndMovesItsEndTick() {
    drinkOwn(EffectInstance.of(BrewHookKit.STRENGTH, 100, 0));

    assertThat(BrewHold.retime(bench.player, BrewHookKit.STRENGTH, 1, 400)).isTrue();
    bench.advance(200);

    assertThat(bench.player.effect(BrewHookKit.STRENGTH).amplifier()).isEqualTo(1);
    assertThat(Brews.runningBrews(bench.player)).extracting(EffectInstance::type).containsExactly(BrewHookKit.STRENGTH);
  }

  @Test
  void retimeAndRefillRefuseAnEffectThatIsNotAnOwnBrew() {
    bench.player.addEffect(EffectInstance.of(BrewHookKit.SPEED, 100, 0));

    assertThat(BrewHold.retime(bench.player, BrewHookKit.SPEED, 1, 400)).isFalse();
    assertThat(BrewHold.refill(bench.player, BrewHookKit.SPEED)).isFalse();
    assertThat(bench.player.effect(BrewHookKit.SPEED).amplifier()).isZero();
  }

  @Test
  void refillGivesTheBrewedLevelAndLengthAgain() {
    drinkOwn(EffectInstance.of(BrewHookKit.SPEED, 300, 1));
    BrewHold.retime(bench.player, BrewHookKit.SPEED, 0, 50);

    assertThat(BrewHold.refill(bench.player, BrewHookKit.SPEED)).isTrue();

    assertThat(bench.player.effect(BrewHookKit.SPEED)).isEqualTo(EffectInstance.of(BrewHookKit.SPEED, 300, 1));
  }
}
