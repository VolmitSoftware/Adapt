package art.arcane.adapt.content.mutation.pairs.golemancy;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.skill.GolemancyDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** A golem working with an item in its hands, where clients draw golem layers; elsewhere nothing shows. */
final class GolemHands {
  /** Ticks between the items a golem ferries, and how long each stays in its hands. */
  static final int STEP_TICKS = 10;

  private GolemHands() {
  }

  static boolean available() {
    return LayerPort.current().available();
  }

  /** Shows one of {@code item} in the golem's hands for {@code ticks} with a swing; false where layers are not drawn. */
  static boolean hold(MobRef golem, @Nullable ItemRef item, int ticks) {
    LayerPort layers = LayerPort.current();
    if (!layers.available() || item == null || item.isEmpty() || !golem.isValid()) {
      return false;
    }
    layers.show(golem, LayerSpec.of(GolemancyDeclarations.LAYER_CARRIED).item(item.copyWithAmount(1)).forTicks(Math.max(1, ticks)));
    golem.swingHand(Hand.MAIN_HAND);
    return true;
  }

  /**
   * Each item in turn in the golem's hands and tossed to {@code to}, {@link #STEP_TICKS} apart; false where layers are
   * not drawn.
   */
  static boolean ferry(MobRef golem, Loc to, List<ItemRef> items) {
    if (!available() || items.isEmpty()) {
      return false;
    }
    for (int index = 0; index < items.size(); index++) {
      ItemRef item = items.get(index);
      AdaptApi.scheduler().runEntity(golem, () -> {
        golem.lookAt(to);
        if (hold(golem, item, STEP_TICKS)) {
          Golems.toss(golem, to, item.copyWithAmount(1));
        }
      }, (long) index * STEP_TICKS);
    }
    return true;
  }
}
