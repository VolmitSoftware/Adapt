package art.arcane.adapt.content.input;

import art.arcane.adapt.api.input.KeyEdge;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BindingRouteTest {
  @Test
  void vanillaGestureActsWithoutBindings() {
    assertTrue(BindingRoute.vanilla(false, false));
  }

  @Test
  void vanillaGestureActsWhileTheBindingFollowsItsKey() {
    assertTrue(BindingRoute.vanilla(true, true));
  }

  @Test
  void vanillaGestureStopsOnceTheBindingHasItsOwnKey() {
    assertFalse(BindingRoute.vanilla(true, false));
  }

  @Test
  void ownKeyFiresOnPress() {
    assertTrue(BindingRoute.fires(KeyEdge.PRESS, false));
    assertFalse(BindingRoute.fires(KeyEdge.RELEASE, false));
  }

  @Test
  void followingKeyLeavesTheActionToTheVanillaGesture() {
    assertFalse(BindingRoute.fires(KeyEdge.PRESS, true));
    assertFalse(BindingRoute.fires(KeyEdge.RELEASE, true));
  }

  @Test
  void eachKeyedEdgeHasExactlyOneRoute() {
    for (boolean following : new boolean[]{true, false}) {
      boolean vanilla = BindingRoute.vanilla(true, following);
      boolean binding = BindingRoute.fires(KeyEdge.PRESS, following);
      assertTrue(vanilla != binding);
    }
  }

  @Test
  void bindingsDropOnlyTheGestureChoices() {
    PlayerPreference<CommonPreferences.Toggle> sneak = CommonPreferences.toggle("sneak");
    PlayerPreference<CommonPreferences.Toggle> sounds = CommonPreferences.toggle("sounds");
    List<PlayerPreference<?>> all = List.of(CommonPreferences.ENABLED, sneak, sounds);

    assertEquals(List.of(CommonPreferences.ENABLED, sounds), BindingRoute.preferences(true, all, List.of(sneak)));
  }

  @Test
  void withoutBindingsEveryGestureChoiceStays() {
    PlayerPreference<CommonPreferences.Toggle> sneak = CommonPreferences.toggle("sneak");
    List<PlayerPreference<?>> all = List.of(CommonPreferences.ENABLED, sneak);

    assertEquals(all, BindingRoute.preferences(false, all, List.of(sneak)));
  }
}
