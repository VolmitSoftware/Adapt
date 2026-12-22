package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.content.golem.GolemRoster;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class RosterGuiActionsTest {
  @Test
  void theFirstActionOfferingAnIconIsShownAndClicked() {
    PlayerRef viewer = mock(PlayerRef.class);
    GolemRoster.GolemEntry entry = mock(GolemRoster.GolemEntry.class);
    ItemRef icon = mock(ItemRef.class);
    List<String> clicked = new ArrayList<>();
    RosterGui.RosterAction silent = new RosterGui.RosterAction() {
      @Override
      public ItemRef icon(PlayerRef player, GolemRoster.GolemEntry golem) {
        return null;
      }

      @Override
      public void click(PlayerRef player, GolemRoster.GolemEntry golem) {
        clicked.add("silent");
      }
    };
    RosterGui.RosterAction stepTo = new RosterGui.RosterAction() {
      @Override
      public ItemRef icon(PlayerRef player, GolemRoster.GolemEntry golem) {
        return icon;
      }

      @Override
      public void click(PlayerRef player, GolemRoster.GolemEntry golem) {
        clicked.add("step");
      }
    };
    assertThat(RosterGui.offer(viewer, entry)).isNull();
    RosterGui.registerAction(silent);
    RosterGui.registerAction(stepTo);
    try {
      RosterGui.Offer offer = RosterGui.offer(viewer, entry);
      assertThat(offer).isNotNull();
      assertThat(offer.icon()).isSameAs(icon);
      offer.action().click(viewer, entry);
    } finally {
      RosterGui.unregisterAction(silent);
      RosterGui.unregisterAction(stepTo);
    }
    assertThat(clicked).containsExactly("step");
    assertThat(RosterGui.offer(viewer, entry)).isNull();
  }
}
