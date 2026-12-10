package art.arcane.adapt.client.view;

import java.util.List;
import java.util.Objects;

/**
 * One Mastery of a skill: its id, name, the icon of its first member, the ids of the adaptations it binds and its
 * joint effect (empty when it declares none), and the label of the button that opens its own menu once bought (empty
 * when it has none).
 */
public record MasteryView(String id, String name, IconRef icon, List<String> members, String perk, String menu) {
  public MasteryView {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(icon, "icon");
    Objects.requireNonNull(perk, "perk");
    Objects.requireNonNull(menu, "menu");
    members = List.copyOf(members);
  }
}
