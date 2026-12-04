package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.player.DiscoveryKind;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.discovery.FirstVisits;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.GeneratedStructure;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Trailblazer's first visits as one ability sees them, kept in the player's stats under the ability's own name so
 * several abilities can each react once. The first check seeds the record with the biomes the Discovery skill has
 * already recorded; a structure counts only while Trailblazer has not recorded it before.
 */
public final class FirstSight {
  private static final String TRAILBLAZER_STRUCTURE = "discovery.trailblazer.structure.";

  private final String prefix;

  /** {@code name} keeps this ability's record apart, such as {@code local-remedy}. */
  public FirstSight(String name) {
    this.prefix = "discovery.pairs." + name + ".";
  }

  /** Records where the player stands; the first visit it is, or null when it is none. */
  public @Nullable Visit check(@Nullable PlayerProfile data, PlayerRef player) {
    return check(data, player.location());
  }

  /** Records {@code at} as visited for the player, such as where their pet stands; the first visit it is, or null. */
  public @Nullable Visit check(@Nullable PlayerProfile data, Loc at) {
    WorldRef world = at.world();
    if (data == null || world == null) {
      return null;
    }
    Id biome = world.blockAt(at).biome();
    if (data.stat(prefix + "seeded") <= 0) {
      seed(data, biome);
      return null;
    }
    if (biome != null && data.stat(biomeKey(biome)) <= 0) {
      data.addStat(biomeKey(biome), 1);
      return new Visit(Kind.BIOME, biome, at);
    }
    for (GeneratedStructure structure : FirstVisits.structuresAround(at)) {
      String key = prefix + "structure." + structure.structure();
      if (data.stat(key) > 0) {
        continue;
      }
      data.addStat(key, 1);
      if (data.stat(TRAILBLAZER_STRUCTURE + structure.structure()) <= 0) {
        return new Visit(Kind.STRUCTURE, structure.structure(), at);
      }
    }
    return null;
  }

  /** Records the biome at {@code at} as visited for the player; whether it is the first visit there. */
  public boolean firstBiome(@Nullable PlayerProfile data, Loc at) {
    WorldRef world = at.world();
    if (data == null || world == null) {
      return false;
    }
    Id biome = world.blockAt(at).biome();
    if (data.stat(prefix + "seeded") <= 0) {
      seed(data, biome);
      return false;
    }
    if (biome == null || data.stat(biomeKey(biome)) > 0) {
      return false;
    }
    data.addStat(biomeKey(biome), 1);
    return true;
  }

  private void seed(PlayerProfile data, @Nullable Id here) {
    for (String biome : data.discoveries(DiscoveryKind.BIOME)) {
      data.addStat(prefix + "biome." + biome, 1);
    }
    if (here != null && data.stat(biomeKey(here)) <= 0) {
      data.addStat(biomeKey(here), 1);
    }
    data.addStat(prefix + "seeded", 1);
  }

  private String biomeKey(Id biome) {
    return prefix + "biome." + biome;
  }

  public enum Kind {
    BIOME,
    STRUCTURE
  }

  /** A first visit: a biome or a structure type, and where the player stood. */
  public record Visit(Kind kind, Id type, Loc at) {
  }
}
