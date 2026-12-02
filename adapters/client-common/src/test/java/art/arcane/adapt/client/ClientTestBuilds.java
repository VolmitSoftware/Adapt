package art.arcane.adapt.client;

import art.arcane.adapt.client.protocol.BuildStamp;

import java.util.Map;

public final class ClientTestBuilds {
    public static final BuildStamp BUILD = new BuildStamp("3.0.0", "test", "Fabric", "26.3", Map.of());

    private ClientTestBuilds() {
    }
}
