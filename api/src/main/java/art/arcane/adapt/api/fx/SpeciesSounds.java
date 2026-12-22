package art.arcane.adapt.api.fx;

import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.ApiStatus;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The vanilla sounds of tameable and rideable animals, by species, so a pet or mount effect plays the animal it is on
 * instead of a horse. Every id exists on every supported Minecraft version. A species or voice this table does not know
 * is empty; the effect picks its own fallback.
 */
@ApiStatus.Experimental
public final class SpeciesSounds {
  /** What the animal is doing. */
  public enum Voice {
    AMBIENT, HURT, ANGRY, STEP, SADDLE, JUMP
  }

  private static final List<String> HORSES = List.of("horse", "donkey", "mule", "skeleton_horse", "zombie_horse");
  private static final Map<Id, Map<Voice, Id>> TABLE = new HashMap<>();

  static {
    for (String horse : HORSES) {
      Map<Voice, Id> voices = put(horse);
      voices.put(Voice.AMBIENT, entity(horse, "ambient"));
      voices.put(Voice.HURT, entity(horse, "hurt"));
      voices.put(Voice.STEP, entity("horse", "step"));
      voices.put(Voice.SADDLE, entity("horse", "saddle"));
      voices.put(Voice.JUMP, entity("horse", "jump"));
    }
    for (String horse : List.of("horse", "donkey", "mule")) {
      put(horse).put(Voice.ANGRY, entity(horse, "angry"));
    }
    animal("camel", "camel", Voice.STEP, Voice.SADDLE).put(Voice.JUMP, entity("camel", "dash"));
    animal("llama", "llama", Voice.STEP).put(Voice.ANGRY, entity("llama", "angry"));
    animal("trader_llama", "llama", Voice.STEP).put(Voice.ANGRY, entity("llama", "angry"));
    animal("pig", "pig", Voice.STEP, Voice.SADDLE);
    animal("strider", "strider", Voice.STEP, Voice.SADDLE);
    animal("wolf", "wolf", Voice.STEP).put(Voice.ANGRY, entity("wolf", "growl"));
    animal("cat", "cat").put(Voice.ANGRY, entity("cat", "hiss"));
    animal("parrot", "parrot", Voice.STEP);
  }

  private SpeciesSounds() {
  }

  /** The sound {@code species} makes for {@code voice}, or empty when it has none here. */
  public static Optional<Id> of(Id species, Voice voice) {
    Map<Voice, Id> voices = species == null ? null : TABLE.get(species);
    return voices == null ? Optional.empty() : Optional.ofNullable(voices.get(voice));
  }

  private static Map<Voice, Id> animal(String species, String sounds, Voice... events) {
    Map<Voice, Id> voices = put(species);
    voices.put(Voice.AMBIENT, entity(sounds, "ambient"));
    voices.put(Voice.HURT, entity(sounds, "hurt"));
    for (Voice event : events) {
      voices.put(event, entity(sounds, event.name().toLowerCase(Locale.ROOT)));
    }
    return voices;
  }

  private static Map<Voice, Id> put(String species) {
    return TABLE.computeIfAbsent(Id.minecraft(species), (Id missing) -> new EnumMap<>(Voice.class));
  }

  private static Id entity(String species, String event) {
    return Id.minecraft("entity." + species + "." + event);
  }
}
