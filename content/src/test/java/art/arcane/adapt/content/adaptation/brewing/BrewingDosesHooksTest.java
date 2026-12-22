package art.arcane.adapt.content.adaptation.brewing;

import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.testkit.FakeItem;
import art.arcane.adapt.testkit.FakeLiving;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Dose lookups by effect or potion, metered doses, quiet drinks and the take and dose listeners. */
class BrewingDosesHooksTest extends BrewHooksBase {
  private ItemRef own(EffectInstance effect) {
    return BrewHookKit.brewed(bench.player, Potions.Type.REGULAR, effect);
  }

  @Test
  void findWithAMatchSkipsTheOffHandAndTakesTheFirstOwnHotbarBrewThatPasses() {
    bench.player.inventory().setOffHand(own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)));
    ItemRef stranger = Potions.of(Potions.Type.REGULAR).addEffect(EffectInstance.of(BrewHookKit.POISON, 600, 0)).build();
    Brews.stamp(stranger, UUID.randomUUID());
    bench.player.inventory().setItem(1, stranger);
    bench.player.inventory().setItem(2, own(EffectInstance.of(BrewHookKit.POISON, 600, 0)));

    BrewingDoses.Dose dose = BrewingDoses.find(bench.player, Brews::anyHarmful);

    assertThat(dose).isNotNull();
    assertThat(dose.bottle()).isSameAs(bench.player.inventory().item(2));
    assertThat(BrewingDoses.find(bench.player, (List<EffectInstance> effects) -> true).effects())
        .containsExactly(EffectInstance.of(BrewHookKit.SPEED, 600, 0));
    assertThat(BrewingDoses.find(bench.player, (List<EffectInstance> effects) -> false)).isNull();
  }

  @Test
  void findCarriedSearchesTheHotbarAndFindMatchingTheOffHandFirst() {
    bench.player.inventory().setOffHand(own(EffectInstance.of(BrewHookKit.POISON, 600, 0)));
    bench.player.inventory().setItem(3, own(EffectInstance.of(BrewHookKit.REGENERATION, 600, 0)));

    assertThat(BrewingDoses.findCarried(bench.player, (List<EffectInstance> effects) -> Brews.carries(effects,
        List.of(BrewHookKit.REGENERATION))).bottle()).isSameAs(bench.player.inventory().item(3));
    assertThat(BrewingDoses.findCarried(bench.player, Brews::anyHarmful)).isNull();
    assertThat(BrewingDoses.findMatching(bench.player, (ItemRef potion) -> Brews.brewedBy(potion, bench.player))
        .bottle()).isSameAs(bench.player.inventory().offHand());
    assertThat(BrewingDoses.findMatching(bench.player, (ItemRef potion) -> false)).isNull();
  }

  @Test
  void effectsReadAnOpenedBottleAndNothingFromAPlainItem() {
    bench.player.inventory().setOffHand(own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)));
    BrewingDoses.take(bench.player, BrewingDoses.find(bench.player));

    assertThat(BrewingDoses.effects(bench.player.inventory().offHand())).containsExactly(EffectInstance.of(BrewHookKit.SPEED, 600, 0));
    assertThat(BrewingDoses.effects(FakeItem.of("stick"))).isEmpty();
    assertThat(BrewingDoses.effects((ItemRef) null)).isEmpty();
  }

  @Test
  void spendTakesAQuarterEveryNUsesAndKeepsTheCountOnTheBottle() {
    bench.player.inventory().setOffHand(own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)));

    assertThat(BrewingDoses.spend(bench.player, BrewingDoses.find(bench.player), 3)).isFalse();
    assertThat(BrewingDoses.spend(bench.player, BrewingDoses.find(bench.player), 3)).isFalse();
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isFalse();
    assertThat(BrewingDoses.spend(bench.player, BrewingDoses.find(bench.player), 3)).isTrue();
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isTrue();
    assertThat(BrewingDoses.spend(bench.player, BrewingDoses.find(bench.player), 1)).isTrue();
  }

  @Test
  void takeQuietGivesStretchedEffectsAndTellsTheTakeListeners() {
    List<EffectInstance> heard = new ArrayList<>();
    BrewingDoses.onTake(Id.adapt("test/take"), (PlayerRef player, List<EffectInstance> effects) -> heard.addAll(effects));
    bench.player.inventory().setOffHand(own(EffectInstance.of(BrewHookKit.SPEED, 600, 0)));

    BrewingDoses.takeQuiet(bench.player, BrewingDoses.find(bench.player), 1.5D);
    BrewingDoses.onTake(Id.adapt("test/take"), (PlayerRef player, List<EffectInstance> effects) -> {
    });

    assertThat(bench.player.effect(BrewHookKit.SPEED).durationTicks()).isEqualTo(900);
    assertThat(heard).containsExactly(EffectInstance.of(BrewHookKit.SPEED, 600, 0));
    assertThat(BrewingDoses.opened(bench.player.inventory().offHand())).isTrue();
  }

  @Test
  void doseTargetAppliesByProtectionRulesAndReportsWhatWasGiven() {
    FakeLiving zombie = BrewHookKit.zombie(bench, 3.5D);
    FakeLiving wolf = BrewHookKit.pet(bench, 2.5D);
    List<String> heard = new ArrayList<>();
    BrewingDoses.onDose(Id.adapt("test/dose"), (PlayerRef player, LivingRef target, List<EffectInstance> effects) ->
        heard.add(target.type().path() + ":" + effects.size()));
    List<EffectInstance> brew = List.of(EffectInstance.of(BrewHookKit.POISON, 200, 0), EffectInstance.of(BrewHookKit.SPEED, 200, 0));

    BrewingDoses.doseTarget(BrewHookKit.gate(), bench.player, zombie, brew);
    BrewingDoses.doseTarget(BrewHookKit.gate(), bench.player, wolf, brew);
    BrewingDoses.doseTarget(BrewHookKit.gate(), bench.player, bench.player, brew);
    BrewingDoses.onDose(Id.adapt("test/dose"), (PlayerRef player, LivingRef target, List<EffectInstance> effects) -> {
    });

    assertThat(heard).containsExactly("zombie:2", "wolf:1");
    assertThat(wolf.effect(BrewHookKit.POISON)).isNull();
    assertThat(zombie.effect(BrewHookKit.POISON)).isNotNull();
  }
}
