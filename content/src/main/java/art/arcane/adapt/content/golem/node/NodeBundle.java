package art.arcane.adapt.content.golem.node;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.entity.display.TextDisplayRef;

import java.util.List;

/** A node shown with displays: its full face icon, the small mark that stands in for it off focus, its hitbox and label. */
public record NodeBundle(ItemDisplayRef icon, ItemDisplayRef mark, EntityRef hitbox, TextDisplayRef label) {
  public List<EntityRef> entities() {
    return List.of(icon, mark, hitbox, label);
  }
}
