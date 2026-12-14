package art.arcane.adapt.pack.link;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.AdaptEnvironment;
import art.arcane.adapt.platform.PlatformLog;
import art.arcane.adapt.util.config.TomlCodec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PackDeliveryTest {
  private final PlatformLog previousLog = AdaptEnvironment.log();
  private final Path previousData = AdaptEnvironment.dataDirectory();
  private PackHost host;

  @AfterEach
  void restore() {
    AdaptEnvironment.install(previousLog, () -> previousData);
    if (host != null) {
      host.stop();
    }
  }

  @Test
  void aListenerOnAPrivateAddressLogsOneLineNamingTheConfigKeys() throws IOException {
    RecordingLog log = install();

    host = PackDelivery.openHost(listener(""));

    assertThat(host).isNotNull();
    assertThat(log.warnings).containsExactly("Players are offered the Adapt pack at http://127.0.0.1:" + host.port()
        + ", a private address, only when they connect from a private network. Set pack.publicUrl to the address "
        + "players reach, or pack.externalUrl to a pack you host elsewhere.");
    assertThat(log.infos).containsExactly("Serving the Adapt pack on 127.0.0.1:" + host.port() + ".");
  }

  @Test
  void aListenerWithAPublicUrlLogsNoWarning() throws IOException {
    RecordingLog log = install();

    host = PackDelivery.openHost(listener("http://play.example.com:8164"));

    assertThat(host).isNotNull();
    assertThat(log.warnings).isEmpty();
  }

  @Test
  void theReleaseReachesEveryoneEvenWhenTheListenerIsPrivate() throws IOException {
    host = PackHost.serve("127.0.0.1", 0, "");
    PackArtifact artifact = TestPacks.pack("a");
    PackRelease release = new PackRelease("https://github.test/Adapt.Pack.zip", () -> { });
    release.serve(artifact.sha1Hex());

    assertThat(PackDelivery.reach(release, host, artifact)).isEqualTo(PackOffers.Reach.EVERYONE);
    assertThat(PackDelivery.reach(null, host, artifact)).isEqualTo(PackOffers.Reach.PRIVATE_NETWORKS);
    assertThat(PackDelivery.reach(release, host, TestPacks.pack("b"))).isEqualTo(PackOffers.Reach.PRIVATE_NETWORKS);

    release.report(artifact, PackState.DOWNLOAD_FAILED);
    assertThat(PackDelivery.reach(release, host, artifact)).isEqualTo(PackOffers.Reach.PRIVATE_NETWORKS);
  }

  @Test
  void aPublicUrlOrExternalHostReachesEveryone() throws IOException {
    PackArtifact artifact = TestPacks.pack("a");
    host = PackHost.serve("127.0.0.1", 0, "http://play.example.com:8164");

    assertThat(PackDelivery.reach(null, host, artifact)).isEqualTo(PackOffers.Reach.EVERYONE);
    assertThat(PackDelivery.reach(null, PackHost.external("http://10.0.0.2/{sha1}.zip"), artifact))
        .isEqualTo(PackOffers.Reach.EVERYONE);
  }

  @Test
  void thePackIsUnhostedOnlyWithoutListenerAddressOrMerge() throws IOException {
    assertThat(PackDelivery.unhosted(pack(true, "", false))).isFalse();
    assertThat(PackDelivery.unhosted(pack(false, "https://cdn.example/{sha1}.zip", false))).isFalse();
    assertThat(pack(false, "", true).isMerged()).isTrue();
    assertThat(pack(false, "https://cdn.example/{sha1}.zip", false).getExternalUrl()).isNotEmpty();
    assertThat(PackDelivery.unhosted(pack(false, "", true))).isFalse();

    assertThat(PackDelivery.unhosted(pack(false, "", false))).isTrue();
  }

  @Test
  void mergedIsOffByDefault() {
    assertThat(new AdaptConfig().getPack().isMerged()).isFalse();
  }

  private static AdaptConfig.Pack pack(boolean serve, String externalUrl, boolean merged) throws IOException {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String edited = canonical.replaceAll("(?m)^serve = true$", "serve = " + serve)
        .replaceAll("(?m)^externalUrl = \"\"$", "externalUrl = \"" + externalUrl + "\"")
        .replaceAll("(?m)^merged = false$", "merged = " + merged);
    return TomlCodec.fromToml(edited, AdaptConfig.class).getPack();
  }

  private static AdaptConfig.Pack listener(String publicUrl) throws IOException {
    String canonical = TomlCodec.toToml(new AdaptConfig(), "core-config");
    String edited = canonical.replaceAll("(?m)^bind = \"0\\.0\\.0\\.0\"$", "bind = \"127.0.0.1\"")
        .replaceAll("(?m)^port = 8164$", "port = 0")
        .replaceAll("(?m)^publicUrl = \"\"$", "publicUrl = \"" + publicUrl + "\"");
    AdaptConfig.Pack pack = TomlCodec.fromToml(edited, AdaptConfig.class).getPack();
    assertThat(pack.getBind()).isEqualTo("127.0.0.1");
    assertThat(pack.getPort()).isZero();
    assertThat(pack.getPublicUrl()).isEqualTo(publicUrl);
    return pack;
  }

  private RecordingLog install() {
    RecordingLog log = new RecordingLog();
    AdaptEnvironment.install(log, () -> previousData);
    return log;
  }

  private static final class RecordingLog implements PlatformLog {
    private final List<String> infos = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    @Override
    public void info(String message) {
      infos.add(message);
    }

    @Override
    public void warn(String message) {
      warnings.add(message);
    }

    @Override
    public void error(String message, Throwable error) {
      warnings.add(message);
    }

    @Override
    public void verbose(String message) {
    }
  }
}
