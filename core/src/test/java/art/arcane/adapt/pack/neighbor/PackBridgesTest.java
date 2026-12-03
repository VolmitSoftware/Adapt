package art.arcane.adapt.pack.neighbor;

import art.arcane.adapt.pack.link.PackArtifact;
import art.arcane.adapt.pack.link.PackLink;
import art.arcane.adapt.pack.link.PackOffer;
import art.arcane.adapt.pack.link.PackState;
import art.arcane.adapt.pack.link.PackViewers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PackBridgesTest {
  private static final String URL = "http://pack.test/bridge.zip";

  @TempDir
  Path plugins;

  private final UUID player = UUID.randomUUID();
  private final RecordingLink link = new RecordingLink();
  private final PackViewers viewers = new PackViewers();
  private final RecordingHost host = new RecordingHost();
  private final PackArtifact adapt = NeighborFixtures.adaptPack();
  private long now = 1_000_000L;
  private PackBridges bridges;

  @BeforeEach
  void start() {
    bridges = new PackBridges(link, viewers, new NeighborPacks(plugins, plugins.resolve("Adapt"), List::of), host, () -> now);
    bridges.follow();
    bridges.pack(adapt);
  }

  @Test
  void aPlayerWhoLoadsTheAdaptPackGetsTheBridgeOnTop() {
    neighbor("paper");
    bridges.refresh();
    assertThat(link.sent).isEmpty();

    load();

    PackArtifact bridge = host.published.getLast();
    assertThat(link.sent).containsExactly("offer " + bridge.id());
    assertThat(link.offers.getLast()).isEqualTo(new PackOffer(bridge.id(), URL, bridge.sha1Hex(), "", false));
  }

  @Test
  void withNoSharedItemNothingIsServedOrSent() {
    neighbor("diamond");
    bridges.refresh();
    load();

    assertThat(host.published).isEmpty();
    assertThat(link.sent).isEmpty();
  }

  @Test
  void aNeighbourPackThatAppearsLaterReachesPlayersAlreadyHoldingTheAdaptPack() {
    bridges.refresh();
    load();
    assertThat(link.sent).isEmpty();

    neighbor("paper");
    bridges.refresh();

    assertThat(link.sent).containsExactly("offer " + host.published.getLast().id());
  }

  @Test
  void aChangedNeighbourPackReplacesTheBridgeOnEveryClient() {
    neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact first = host.published.getLast();

    neighbor("paper", "stick");
    bridges.refresh();

    PackArtifact second = host.published.getLast();
    assertThat(second).isNotEqualTo(first);
    assertThat(link.sent).containsExactly("offer " + first.id(), "remove " + first.id(), "offer " + second.id());
  }

  @Test
  void anUnchangedLookSendsNothing() {
    neighbor("paper");
    bridges.refresh();
    load();

    bridges.refresh();

    assertThat(host.published).hasSize(1);
    assertThat(link.sent).hasSize(1);
  }

  @Test
  void losingTheAdaptPackTakesTheBridgeAway() {
    neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact bridge = host.published.getLast();

    viewers.status(player, adapt.id(), PackState.DISCARDED);

    assertThat(link.sent).containsExactly("offer " + bridge.id(), "remove " + bridge.id());
  }

  @Test
  void anotherPackLoadingOverTheBridgePutsItBackOnTopOncePerInterval() {
    neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact bridge = host.published.getLast();
    bridges.status(player, bridge.id(), PackState.LOADED);

    bridges.status(player, UUID.randomUUID(), PackState.LOADED);
    assertThat(link.sent).containsExactly("offer " + bridge.id(), "remove " + bridge.id(), "offer " + bridge.id());

    bridges.status(player, bridge.id(), PackState.DISCARDED);
    bridges.status(player, bridge.id(), PackState.LOADED);
    bridges.status(player, UUID.randomUUID(), PackState.LOADED);
    assertThat(link.sent).hasSize(3);

    now += PackBridges.RESTORE_MILLIS;
    bridges.status(player, UUID.randomUUID(), PackState.LOADED);
    assertThat(link.sent).hasSize(5);
  }

  @Test
  void theAdaptPackLoadingAgainDoesNotMoveTheBridge() {
    neighbor("paper");
    bridges.refresh();
    load();
    bridges.status(player, host.published.getLast().id(), PackState.LOADED);

    bridges.status(player, adapt.id(), PackState.LOADED);

    assertThat(link.sent).hasSize(1);
  }

  @Test
  void aBridgeNoPlayerEverLoadedStopsBeingOfferedAfterAFailedDownload() {
    neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact bridge = host.published.getLast();
    UUID other = UUID.randomUUID();

    bridges.status(player, bridge.id(), PackState.DOWNLOAD_FAILED);
    viewers.offered(other, adapt.id());
    viewers.status(other, adapt.id(), PackState.LOADED);

    assertThat(link.sent).containsExactly("offer " + bridge.id());
  }

  @Test
  void aFailedDownloadAfterAPlayerLoadedTheBridgeKeepsItOffered() {
    neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact bridge = host.published.getLast();
    bridges.status(player, bridge.id(), PackState.LOADED);
    UUID other = UUID.randomUUID();
    viewers.offered(other, adapt.id());
    viewers.status(other, adapt.id(), PackState.LOADED);
    bridges.status(other, bridge.id(), PackState.DOWNLOAD_FAILED);
    UUID third = UUID.randomUUID();

    viewers.offered(third, adapt.id());
    viewers.status(third, adapt.id(), PackState.LOADED);

    assertThat(link.sent).hasSize(3);
  }

  @Test
  void withNothingToServeTheBridgeNoPlayerIsSentIt() {
    host.url = null;
    neighbor("paper");
    bridges.refresh();
    load();

    assertThat(link.sent).isEmpty();
  }

  @Test
  void aNeighbourPackThatGoesAwayWithdrawsTheBridge() throws IOException {
    Path zip = neighbor("paper");
    bridges.refresh();
    load();
    PackArtifact bridge = host.published.getLast();

    Files.delete(zip);
    bridges.refresh();

    assertThat(host.withdrawn).isEqualTo(1);
    assertThat(link.sent).containsExactly("offer " + bridge.id(), "remove " + bridge.id());
  }

  private void load() {
    viewers.offered(player, adapt.id());
    viewers.status(player, adapt.id(), PackState.LOADED);
  }

  private Path neighbor(String... items) {
    Map<String, String> files = new LinkedHashMap<>();
    for (String item : items) {
      files.put("assets/minecraft/items/" + item + ".json", NeighborFixtures.THEIR_PAPER);
    }
    return NeighborFixtures.write(plugins.resolve("ItemsAdder/output/generated.zip"), files);
  }

  private static final class RecordingHost implements PackBridges.Host {
    private final List<PackArtifact> published = new ArrayList<>();
    private String url = URL;
    private int withdrawn;

    @Override
    public PackBridges.Hosted publish(PackArtifact bridge) {
      published.add(bridge);
      return url == null ? null : new PackBridges.Hosted(url, false);
    }

    @Override
    public void withdraw() {
      withdrawn++;
    }
  }

  private static final class RecordingLink implements PackLink {
    private final List<String> sent = new ArrayList<>();
    private final List<PackOffer> offers = new ArrayList<>();

    @Override
    public boolean available() {
      return true;
    }

    @Override
    public void offer(UUID playerId, PackOffer offer) {
      sent.add("offer " + offer.packId());
      offers.add(offer);
    }

    @Override
    public void remove(UUID playerId, UUID packId) {
      sent.add("remove " + packId);
    }

    @Override
    public void disconnect(UUID playerId, String message) {
    }

    @Override
    public InetAddress address(UUID playerId) {
      return null;
    }

    @Override
    public void listen(StatusListener listener) {
    }
  }
}
