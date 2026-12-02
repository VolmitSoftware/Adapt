package art.arcane.adapt.client.link;

import art.arcane.adapt.AdaptConfig;
import art.arcane.adapt.client.protocol.BuildStamp;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ClientRefusalTest {
  private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
  private static final BuildStamp SERVER = new BuildStamp("3.0.0", "abc123", "Fabric", "26.3", Map.of("adapt", "1", "example", "2"));
  private static final BuildStamp CLIENT = new BuildStamp("3.0.0", "def456", "Fabric", "26.3", Map.of("adapt", "1"));

  @Test
  void aMissingModNamesTheBuildToInstallAndWhereToGetIt() {
    String text = ClientRefusal.missing(SERVER).text(PLAYER);

    assertThat(text).isEqualTo("This server requires the Adapt mod. Install Adapt 3.0.0 for Fabric 26.3. "
        + AdaptConfig.get().getClient().getModUrl());
  }

  @Test
  void aMismatchNamesBothBuilds() {
    String text = ClientRefusal.mismatch(SERVER, CLIENT).text(PLAYER);

    assertThat(text).startsWith("Adapt version mismatch. Server: 3.0.0 build abc123. You: 3.0.0 build def456.");
  }

  @Test
  void aContentMismatchListsTheDifferingNamespaces() {
    ClientRefusal refusal = ClientRefusal.content(SERVER, CLIENT);

    assertThat(refusal.namespaces()).isEqualTo(List.of("example"));
    assertThat(refusal.text(PLAYER)).isEqualTo("Adapt content mismatch. Missing or different on your side: example.");
  }
}
