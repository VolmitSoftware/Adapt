package art.arcane.adapt.api.internal;

import art.arcane.adapt.platform.menu.MenuSkin;
import org.jetbrains.annotations.ApiStatus;

import java.util.Map;
import java.util.TreeMap;

/**
 * Keys of {@link MenuSkin#data()} shared by the server menus that fill them and the client screens that read them.
 * {@code slot.<n>} names the part in chest slot {@code n}; the golem keys describe the golem a main golem menu shows.
 */
@ApiStatus.Internal
public final class SkinData {
  public static final String SLOT = "slot.";
  /** The skin id of the golem menu's main page. */
  public static final String GOLEM = "golemancy:golem";
  /** Body id: {@code iron}, {@code copper}, {@code frost} or {@code bone}. */
  public static final String GOLEM_BODY = "golem.body";
  /** Mode id: {@code work}, {@code follow}, {@code stay} or {@code home}. */
  public static final String GOLEM_MODE = "golem.mode";
  /** The mode's name in the viewer's language. */
  public static final String GOLEM_MODE_NAME = "golem.mode-name";
  public static final String GOLEM_HEALTH = "golem.health";
  public static final String GOLEM_MAX_HEALTH = "golem.max-health";
  /** {@code true} while the golem is dormant. */
  public static final String GOLEM_DORMANT = "golem.dormant";
  /** What the golem is doing, in the viewer's language; empty when idle. */
  public static final String GOLEM_STATUS = "golem.status";

  private SkinData() {
  }

  public static String slot(int slot) {
    return SLOT + slot;
  }

  /** The part id of every slot {@code skin} names, by slot; entries with a malformed slot are skipped. */
  public static Map<Integer, String> parts(MenuSkin skin) {
    TreeMap<Integer, String> parts = new TreeMap<>();
    for (Map.Entry<String, String> entry : skin.data().entrySet()) {
      if (!entry.getKey().startsWith(SLOT)) {
        continue;
      }
      try {
        parts.put(Integer.parseInt(entry.getKey().substring(SLOT.length())), entry.getValue());
      } catch (NumberFormatException malformed) {
        // A key from a newer server that is not a slot number: not a part this client can place.
      }
    }
    return parts;
  }
}
