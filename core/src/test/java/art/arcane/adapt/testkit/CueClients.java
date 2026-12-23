package art.arcane.adapt.testkit;

import art.arcane.adapt.AdaptPorts;
import art.arcane.adapt.api.client.ClientFeature;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.internal.ClientFeatures;
import art.arcane.adapt.api.internal.PackLookViewers;
import art.arcane.adapt.client.link.FidelityChannels;
import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;
import art.arcane.adapt.client.protocol.fidelity.FxFrame;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Players whose client draws cues on a plugin server: which cues each one was sent, and which displays it and everybody
 * else was shown. Needs the platform's own {@link FakeViewers}; closing the {@link TestAdapt} uninstalls it.
 */
public final class CueClients implements FidelityChannels.Transport, ClientFeatures, PackLookViewers {
  /** Director ticks after which the effects have counted a new player as a viewer. */
  private static final int VIEWER_REFRESH = 7;

  private final TestAdapt adapt;
  private final Set<UUID> modded = new HashSet<>();
  private final Set<UUID> packed = new HashSet<>();
  private final Map<UUID, List<Id>> cues = new HashMap<>();

  private CueClients(TestAdapt adapt) {
    this.adapt = adapt;
  }

  /** Gives every player of {@code players} the client mod and lets the world spawn displays. */
  public static CueClients install(TestAdapt adapt, PlayerRef... players) {
    CueClients clients = new CueClients(adapt);
    for (PlayerRef player : players) {
      clients.modded.add(player.uuid());
    }
    adapt.platform().world().spawnDisplays();
    AdaptPorts.install(FidelityChannels.Transport.class, clients);
    AdaptPorts.install(ClientFeatures.class, clients);
    AdaptPorts.install(PackLookViewers.class, clients);
    clients.refresh();
    return clients;
  }

  /** A player without the mod standing at {@code x, y, z}, known to the effects from now on. */
  public FakePlayer plain(double x, double y, double z) {
    FakePlayer player = adapt.platform().player("Plain", x, y, z);
    adapt.join(player);
    refresh();
    return player;
  }

  /** {@code player} also loaded the resource pack. */
  public CueClients pack(PlayerRef player) {
    packed.add(player.uuid());
    return this;
  }

  /** The cues {@code player}'s client was sent, attached ones included, in order. */
  public List<Id> cues(PlayerRef player) {
    return List.copyOf(cues.getOrDefault(player.uuid(), List.of()));
  }

  /** What each display {@code player} was shown looks like, in order: a block, an item or an item model. */
  public List<Id> shown(PlayerRef player) {
    List<Id> looks = new ArrayList<>();
    for (FakeDisplay display : adapt.platform().world().displays()) {
      if (display.shownTo(player)) {
        looks.add(display.look());
      }
    }
    return looks;
  }

  @Override
  public boolean has(UUID player, int capabilityBit) {
    return capabilityBit == FidelityProtocol.FX_CUES && modded.contains(player);
  }

  @Override
  public void send(UUID player, FxFrame frame, FxPriority priority) {
    if (frame instanceof FxFrame.Cue cue) {
      note(player, cue.cue());
    } else if (frame instanceof FxFrame.CueAttach attach) {
      note(player, attach.cue());
    }
  }

  @Override
  public boolean renders(PlayerRef viewer, ClientFeature feature) {
    return feature == ClientFeature.FX_CUES && modded.contains(viewer.uuid());
  }

  @Override
  public boolean loaded(PlayerRef viewer) {
    return packed.contains(viewer.uuid());
  }

  private void refresh() {
    for (int tick = 0; tick < VIEWER_REFRESH; tick++) {
      adapt.core().getFxDirector().onTick();
    }
  }

  private void note(UUID player, Id cue) {
    cues.computeIfAbsent(player, (UUID ignored) -> new ArrayList<>()).add(cue);
  }
}
