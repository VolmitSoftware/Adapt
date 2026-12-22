package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** A running effect counts as from a potion only when a potion gave it or a path marked it. */
class PotionOriginTest extends BrewHooksBase {
  @Test
  void aBeaconEffectIsNotFromAPotionUntilMarked() {
    bench.player.addEffect(EffectInstance.of(BrewHookKit.SPEED, 200, 0));

    assertThat(PotionOrigin.fromPotion(bench.player, BrewHookKit.SPEED)).isFalse();
    PotionOrigin.mark(bench.player, BrewHookKit.SPEED);
    assertThat(PotionOrigin.fromPotion(bench.player, BrewHookKit.SPEED)).isTrue();
  }

  @Test
  void aDrunkEffectIsFromAPotionOnlyWhileItRuns() {
    new PotionRecord.Listener().on(new PlayerItemConsumeEvent(bench.player, Potions.of(Potions.Type.REGULAR)
        .addEffect(EffectInstance.of(BrewHookKit.STRENGTH, 200, 0)).build(), Hand.MAIN_HAND, null));

    assertThat(PotionOrigin.fromPotion(bench.player, BrewHookKit.STRENGTH)).isFalse();
    bench.player.addEffect(EffectInstance.of(BrewHookKit.STRENGTH, 200, 0));
    assertThat(PotionOrigin.fromPotion(bench.player, BrewHookKit.STRENGTH)).isTrue();
  }

  @Test
  void markingAnEffectThatIsNotRunningDoesNothing() {
    PotionOrigin.mark(bench.player, BrewHookKit.POISON);

    assertThat(PotionRecord.given(bench.player, BrewHookKit.POISON)).isNull();
  }
}
