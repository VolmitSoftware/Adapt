package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A client that draws marks as a real one does: one mark for each channel, key and viewer, the latest winning. */
final class HunterMarks implements MarkPort {
  private final Map<String, Object> drawn = new LinkedHashMap<>();

  @Override
  public boolean renders(PlayerRef viewer) {
    return true;
  }

  @Override
  public boolean entity(String channel, String key, PlayerRef viewer, EntityRef entity, MarkStyle style, int ticks) {
    drawn.put(slot(channel, key, viewer.uuid()), entity.uuid());
    return true;
  }

  @Override
  public boolean pointer(String channel, String key, PlayerRef viewer, Loc target, Pointer kind, MarkStyle style, int ticks) {
    drawn.put(slot(channel, key, viewer.uuid()), target);
    return true;
  }

  @Override
  public void clearViewerKey(String channel, String key, UUID viewerId) {
    drawn.remove(slot(channel, key, viewerId));
  }

  List<UUID> outlined() {
    return drawn.values().stream().filter(UUID.class::isInstance).map(UUID.class::cast).toList();
  }

  List<Loc> pointedAt() {
    return drawn.values().stream().filter(Loc.class::isInstance).map(Loc.class::cast).toList();
  }

  private static String slot(String channel, String key, UUID viewer) {
    return channel + "/" + key + "/" + viewer;
  }
}
