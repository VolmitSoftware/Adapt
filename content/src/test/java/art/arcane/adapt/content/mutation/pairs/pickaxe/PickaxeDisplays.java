package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.engine.fx.ViewerDisplayPort;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Records the private displays abilities show, by channel and key. */
final class PickaxeDisplays implements ViewerDisplayPort {
  final List<Shown> shown = new CopyOnWriteArrayList<>();
  final List<Shown> cleared = new CopyOnWriteArrayList<>();

  static PickaxeDisplays install() {
    PickaxeDisplays displays = new PickaxeDisplays();
    AdaptPorts.install(ViewerDisplayPort.class, displays);
    return displays;
  }

  /** The keys shown on {@code channel}. */
  List<String> keys(String channel) {
    return shown.stream().filter((Shown entry) -> entry.channel().equals(channel)).map(Shown::key).toList();
  }

  @Override
  public boolean showBlock(String channel, String key, PlayerRef viewer, Loc location, BlockStateRef block,
                           Rgb glowColor, int durationTicks) {
    shown.add(new Shown(channel, key, durationTicks));
    return true;
  }

  @Override
  public boolean showLine(String channel, String key, PlayerRef viewer, Loc start, Loc end, BlockStateRef block,
                          Rgb glowColor, double thickness, int durationTicks) {
    shown.add(new Shown(channel, key, durationTicks));
    return true;
  }

  @Override
  public boolean showCuboid(String channel, String key, PlayerRef viewer, Loc minimum, Vec3 size,
                            BlockStateRef block, Rgb glowColor, boolean inside, int durationTicks) {
    shown.add(new Shown(channel, key, durationTicks));
    return true;
  }

  @Override
  public boolean showPersistentBlock(String channel, String key, PlayerRef viewer, Loc location,
                                     BlockStateRef block, Rgb glowColor) {
    shown.add(new Shown(channel, key, -1));
    return true;
  }

  @Override
  public boolean isShowing(String channel, String key, UUID viewerId, Loc location) {
    return false;
  }

  @Override
  public void clearViewer(String channel, UUID viewerId) {
  }

  @Override
  public void clearViewerKey(String channel, String key, UUID viewerId) {
    cleared.add(new Shown(channel, key, 0));
  }

  @Override
  public void clearChannel(String channel) {
  }

  record Shown(String channel, String key, int durationTicks) {
  }
}
