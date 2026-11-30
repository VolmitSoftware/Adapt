package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.item.look.ItemLook;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.util.common.misc.CustomModelPort;
import art.arcane.adapt.util.common.misc.ItemLooks;

import java.net.URL;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Stands in for the platform's custom model port and remembers the custom model data number set on each stack, so a
 * test can read back which look an item was given. Install it after the core starts: closing a {@link TestAdapt} clears
 * the ports.
 */
public final class RecordedLooks implements CustomModelPort {
  private final Map<ItemRef, Integer> numbers = Collections.synchronizedMap(new IdentityHashMap<>());

  private RecordedLooks() {
  }

  public static RecordedLooks install() {
    RecordedLooks looks = new RecordedLooks();
    AdaptPorts.install(CustomModelPort.class, looks);
    return looks;
  }

  /** The custom model data number set on exactly this stack, or 0 when none was. */
  public int number(ItemRef item) {
    return numbers.getOrDefault(item, 0);
  }

  @Override
  public int customModelData(ItemRef item) {
    return number(item);
  }

  /** The registered look of this stack, or null when it carries no look number. */
  public ItemLook look(ItemRef item) {
    int number = number(item);
    for (ItemLook look : ItemLooks.LOOKS) {
      if (look.number() == number) {
        return look;
      }
    }
    return null;
  }

  @Override
  public void setCustomModelData(ItemRef item, int model) {
    numbers.put(item, model);
  }

  @Override
  public void setHeadTexture(ItemRef item, String texture, URL skin) {
  }

  @Override
  public void hideAdditionalTooltip(ItemRef item) {
  }
}
