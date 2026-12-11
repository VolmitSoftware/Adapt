package art.arcane.adapt.content.golem.gui;

import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks that node panel controls name a registered look drawn over the item they show. */
public final class PanelLooks {
  private PanelLooks() {
  }

  public static void assertDrawn(List<NodePanelControl> controls) {
    assertThat(controls).isNotEmpty();
    for (NodePanelControl control : controls) {
      assertThat(control.look()).as(control.id() + " look").isNotNull();
      ItemLook look = ItemLooks.look(control.look());
      assertThat(look).as(control.look() + " is registered").isNotNull();
      assertThat(look.material()).as(control.id() + " look material").isEqualTo(control.icon().type());
    }
  }
}
