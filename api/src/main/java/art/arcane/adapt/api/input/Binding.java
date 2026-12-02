package art.arcane.adapt.api.input;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One ability action a player can bind. On a client with the mod it is a key mapping in the Controls screen, in the
 * category of {@code category} (a skill id). Exactly one of {@code follows} and {@code key} is set: the vanilla action
 * whose key it shares by default, or a plain default key. {@code owners} are the ids of the adaptations, mutated
 * adaptations or signatures it activates; the book lists the binding on each owner's page.
 */
@ApiStatus.Experimental
public record Binding(Id id, Id category, @Nullable VanillaAction follows, @Nullable KeyDefault key, Gesture gesture,
                      String nameKey, List<Id> owners) {
  public Binding {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(category, "category");
    Objects.requireNonNull(gesture, "gesture");
    Objects.requireNonNull(nameKey, "nameKey");
    owners = List.copyOf(owners);
    if ((follows == null) == (key == null)) {
      throw new IllegalArgumentException("A binding follows a vanilla action or has a default key, not both: " + id);
    }
  }

  /** Whether the binding activates the adaptation, mutated adaptation or signature {@code owner}. */
  public boolean ownedBy(Id owner) {
    return owners.contains(owner);
  }

  public static Builder builder(Id id, VanillaAction defaultAction) {
    return new Builder(id, Objects.requireNonNull(defaultAction, "defaultAction"), null);
  }

  public static Builder builder(Id id, KeyDefault key) {
    return new Builder(id, null, Objects.requireNonNull(key, "key"));
  }

  public static final class Builder {
    private final Id id;
    private final VanillaAction follows;
    private final KeyDefault key;
    private Id category;
    private Gesture gesture = Gesture.PRESS;
    private String nameKey;
    private final List<Id> owners = new ArrayList<>(1);

    private Builder(Id id, VanillaAction follows, KeyDefault key) {
      this.id = Objects.requireNonNull(id, "id");
      this.follows = follows;
      this.key = key;
      this.category = Id.of(id.namespace(), "general");
      this.nameKey = "key." + id.namespace() + "." + id.path().replace('/', '.');
    }

    /** The skill whose Controls category lists the binding. */
    public Builder category(Id skill) {
      this.category = Objects.requireNonNull(skill, "skill");
      return this;
    }

    public Builder gesture(Gesture value) {
      this.gesture = Objects.requireNonNull(value, "value");
      return this;
    }

    public Builder nameKey(String value) {
      this.nameKey = Objects.requireNonNull(value, "value");
      return this;
    }

    /** An adaptation, mutated adaptation or signature the binding activates; call once per owner. */
    public Builder owner(Id adaptation) {
      Id owner = Objects.requireNonNull(adaptation, "adaptation");
      if (!owners.contains(owner)) {
        owners.add(owner);
      }
      return this;
    }

    public Binding build() {
      return new Binding(id, category, follows, key, gesture, nameKey, owners);
    }
  }
}
