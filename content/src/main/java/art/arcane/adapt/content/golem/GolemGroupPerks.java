package art.arcane.adapt.content.golem;

import art.arcane.adapt.platform.value.Id;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/** Which Golemancy masterwork group perks a golem owner has, for golem code that cannot see the skill. */
public final class GolemGroupPerks {
  public static final Id BINDING = Id.adapt("golemancy/binding");
  public static final Id GOLEMS = Id.adapt("golemancy/golems");
  public static final Id GATHERING = Id.adapt("golemancy/gathering");
  public static final Id LOGISTICS = Id.adapt("golemancy/logistics");
  public static final Id COMMAND = Id.adapt("golemancy/command");

  private static final AtomicReference<Source> SOURCE = new AtomicReference<>();
  private static final AtomicReference<Settings> SETTINGS = new AtomicReference<>(Settings.DEFAULT);

  private GolemGroupPerks() {
  }

  public static void register(Source source) {
    SOURCE.set(Objects.requireNonNull(source));
  }

  public static boolean unregister(Source source) {
    return SOURCE.compareAndSet(source, null);
  }

  public static void configure(Settings settings) {
    SETTINGS.set(Objects.requireNonNull(settings));
  }

  public static Settings settings() {
    return SETTINGS.get();
  }

  /** Whether {@code owner} is online, masterworked Golemancy and learned the group {@code group}; false for an offline owner. */
  public static boolean active(UUID owner, Id group) {
    Source current = SOURCE.get();
    return owner != null && current != null && current.active(owner, group);
  }

  public interface Source {
    boolean active(UUID owner, Id group);
  }

  /**
   * @param linkedNodes nodes of its kind past its work radius a golem with Linked Nodes may also work
   * @param linkRange   farthest a linked node may be from the golem's home, in blocks
   * @param fieldScale  how many times larger on each axis a gathering node works with Wide Fields
   */
  public record Settings(int linkedNodes, double linkRange, double fieldScale) {
    public static final Settings DEFAULT = new Settings(3, 96D, 1.5D);

    public Settings {
      linkedNodes = Math.max(0, linkedNodes);
      linkRange = Double.isFinite(linkRange) ? Math.max(0D, linkRange) : 0D;
      fieldScale = Double.isFinite(fieldScale) ? Math.clamp(fieldScale, 1D, 4D) : 1D;
    }
  }
}
