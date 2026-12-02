package art.arcane.adapt.engine.notification;

import art.arcane.adapt.platform.entity.PlayerRef;

/**
 * The action bar compositor {@link AdaptHud} publishes to. Bukkit installs one over VolmLib's shared HUD so other
 * Volmit plugins' segments merge with Adapt's; without one, {@link AdaptHud} composes Adapt's own segments.
 */
public interface HudPort {
  HudPort NONE = new HudPort() {
    @Override
    public void publish(PlayerRef player, HudSegment segment) {
    }

    @Override
    public void clear(PlayerRef player, String purpose) {
    }

    @Override
    public void clearAll(PlayerRef player) {
    }

    @Override
    public void shutdown() {
    }
  };

  void publish(PlayerRef player, HudSegment segment);

  void clear(PlayerRef player, String purpose);

  void clearAll(PlayerRef player);

  void shutdown();
}
