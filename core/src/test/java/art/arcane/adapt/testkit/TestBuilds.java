package art.arcane.adapt.testkit;

import art.arcane.adapt.client.protocol.BuildStamp;

import java.util.Map;

public final class TestBuilds {
  public static final BuildStamp CLIENT = new BuildStamp("3.0.0", "test", "test", "26.3", Map.of());

  private TestBuilds() {
  }
}
