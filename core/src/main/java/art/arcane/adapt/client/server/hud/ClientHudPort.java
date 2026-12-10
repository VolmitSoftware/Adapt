package art.arcane.adapt.client.server.hud;

import art.arcane.adapt.engine.notification.HudPort;
import art.arcane.adapt.engine.notification.HudSegment;
import art.arcane.adapt.client.protocol.ClientProtocol;
import art.arcane.adapt.client.protocol.FrameLimits;
import art.arcane.adapt.client.protocol.ServerFrame;
import art.arcane.adapt.localization.MarkupPort;
import art.arcane.adapt.platform.entity.PlayerRef;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

/**
 * Sends segments to players with the client HUD as frames and gives everyone else to the wrapped port. The check
 * runs per call, so a player who withdraws gets the action bar again from the next publish.
 */
public final class ClientHudPort implements HudPort {
  private final HudPort delegate;

  public ClientHudPort(HudPort delegate) {
    this.delegate = Objects.requireNonNull(delegate, "delegate");
  }

  @Override
  public void publish(PlayerRef player, HudSegment segment) {
    UUID playerId = player.uuid();
    if (ClientHud.capable(playerId, ClientProtocol.HUD)) {
      String componentJson = null;
      MarkupPort markup = MarkupPort.current();
      if (segment.preparedNoticeMarkup()) {
        componentJson = markup.preparedNoticeComponentJson(segment.noticeMarkup());
      } else if (segment.noticeMarkup().indexOf('<') >= 0) {
        componentJson = markup.noticeComponentJson(segment.noticeMarkup());
      }
      if (componentJson != null && componentJson.getBytes(StandardCharsets.UTF_8).length > FrameLimits.MAX_TEXT_BYTES) {
        componentJson = null;
      }
      var frame = new ServerFrame.HudPublish(segment.purpose(), segment.priority(), segment.ttlMillis(), segment.slots(),
          segment.text(), componentJson);
      if (ClientHud.send(playerId, ClientProtocol.HUD, frame)) {
        return;
      }
    }
    delegate.publish(player, segment);
  }

  @Override
  public void clear(PlayerRef player, String purpose) {
    UUID playerId = player.uuid();
    if (ClientHud.capable(playerId, ClientProtocol.HUD)
        && ClientHud.send(playerId, ClientProtocol.HUD, new ServerFrame.HudClear(purpose))) {
      return;
    }
    delegate.clear(player, purpose);
  }

  @Override
  public void clearAll(PlayerRef player) {
    delegate.clearAll(player);
  }

  @Override
  public void shutdown() {
    delegate.shutdown();
  }
}
