package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** The block outlines an ability showed, by key, for the Stealth ability tests. */
final class RecordingDisplays implements ViewerDisplayPort {
  final List<String> shown = new CopyOnWriteArrayList<>();

  @Override
  public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                           Rgb glowColor, int durationTicks) {
    shown.add(key);
    return true;
  }

  @Override
  public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                          Rgb glowColor, double thickness, int durationTicks) {
    shown.add(key);
    return true;
  }

  @Override
  public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                            BlockStateRef block, Rgb glowColor, boolean inside, int durationTicks) {
    shown.add(key);
    return true;
  }

  @Override
  public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                     BlockStateRef block, Rgb glowColor) {
    shown.add(key);
    return true;
  }

  @Override
  public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
    return shown.contains(key);
  }

  @Override
  public void clearViewer(String channel, UUID viewerId) {
  }

  @Override
  public void clearViewerKey(String channel, String key, UUID viewerId) {
  }

  @Override
  public void clearChannel(String channel) {
  }
}
