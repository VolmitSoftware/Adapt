package art.arcane.adapt.client.protocol;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Which Adapt a peer runs: its version, the id of the exact build, its loader and Minecraft version, and the hash of
 * each content namespace's declarations, sorted by namespace.
 */
public record BuildStamp(String adaptVersion, String buildId, String loader, String minecraftVersion,
                         Map<String, String> declarations) {
  public BuildStamp {
    Objects.requireNonNull(adaptVersion, "adaptVersion");
    Objects.requireNonNull(buildId, "buildId");
    Objects.requireNonNull(loader, "loader");
    Objects.requireNonNull(minecraftVersion, "minecraftVersion");
    declarations = Collections.unmodifiableMap(new TreeMap<>(Objects.requireNonNull(declarations, "declarations")));
  }

  /** True when {@code other} is the same Adapt build; loader and Minecraft version are not compared. */
  public boolean sameBuild(BuildStamp other) {
    return adaptVersion.equals(other.adaptVersion) && buildId.equals(other.buildId);
  }

  /** Namespaces declared differently, or on one side only. */
  public SortedSet<String> differingDeclarations(BuildStamp other) {
    SortedSet<String> differing = new TreeSet<>();
    for (Map.Entry<String, String> entry : declarations.entrySet()) {
      if (!entry.getValue().equals(other.declarations.get(entry.getKey()))) {
        differing.add(entry.getKey());
      }
    }
    for (String namespace : other.declarations.keySet()) {
      if (!declarations.containsKey(namespace)) {
        differing.add(namespace);
      }
    }
    return differing;
  }
}
