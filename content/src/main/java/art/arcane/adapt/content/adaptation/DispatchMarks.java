package art.arcane.adapt.content.adaptation;

import art.arcane.adapt.platform.event.AdaptEvent;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Events one handler marked for a later one. Marks go by dispatch id: Paper builds each priority its own event object,
 * so a kept object never matches at another priority. The oldest mark goes once {@value #KEPT} are kept.
 */
public final class DispatchMarks {
  static final int KEPT = 256;

  private final Set<Long> marked = Collections.synchronizedSet(Collections.newSetFromMap(new LinkedHashMap<>() {
    @Override
    protected boolean removeEldestEntry(Map.Entry<Long, Boolean> eldest) {
      return size() > KEPT;
    }
  }));

  public void mark(AdaptEvent event) {
    marked.add(event.dispatchId());
  }

  public boolean marked(AdaptEvent event) {
    return marked.contains(event.dispatchId());
  }
}
