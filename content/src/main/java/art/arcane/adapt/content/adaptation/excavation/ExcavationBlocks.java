package art.arcane.adapt.content.adaptation.excavation;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ToolRules;
import art.arcane.adapt.api.item.Tools;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ToolKind;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

public final class ExcavationBlocks {
  private static final Set<String> SHOVELABLE = Set.of("clay", "dirt", "coarse_dirt", "rooted_dirt", "farmland",
      "grass_block", "dirt_path", "gravel", "mycelium", "podzol", "sand", "red_sand", "soul_sand", "soul_soil", "snow",
      "snow_block", "mud", "muddy_mangrove_roots");
  private static final Set<String> NATURAL_ROCK = Set.of("stone", "granite", "diorite", "andesite", "deepslate",
      "cobbled_deepslate", "tuff", "calcite", "dripstone_block", "sandstone", "red_sandstone", "terracotta",
      "white_terracotta", "orange_terracotta", "yellow_terracotta", "brown_terracotta", "red_terracotta",
      "light_gray_terracotta", "netherrack", "basalt", "smooth_basalt", "blackstone", "end_stone", "magma_block");
  private static final Map<Object, BiPredicate<PlayerRef, Id>> SOFT_PROVIDERS = new ConcurrentHashMap<>();

  private ExcavationBlocks() {
  }

  /**
   * Soil the Excavation adaptations dig: the vanilla list, a block of another namespace in {@code mineable/shovel},
   * or a block on the Excavation extra-blocks list; never one on its excluded-blocks list.
   */
  public static boolean isShovelable(Id type) {
    ToolRules rules = Tools.rules(ToolKind.SHOVEL);
    if (rules.excludesBlock(type)) {
      return false;
    }
    if (type.isMinecraft()) {
      return SHOVELABLE.contains(type.path()) || rules.blockXp(type).isPresent();
    }
    return Tools.claims(ToolKind.SHOVEL, type);
  }

  /** {@link #isShovelable}, or a type a registered provider counts as soft for {@code player}; ores never. */
  public static boolean softFor(PlayerRef player, Id type) {
    if (isShovelable(type)) {
      return true;
    }
    if (type.path().endsWith("_ore") || type.path().equals("ancient_debris")) {
      return false;
    }
    for (BiPredicate<PlayerRef, Id> provider : SOFT_PROVIDERS.values()) {
      if (provider.test(player, type)) {
        return true;
      }
    }
    return false;
  }

  /** Adds a soft-block source {@link #softFor} reads until the subscription is cancelled. */
  public static Subscription addSoftProvider(BiPredicate<PlayerRef, Id> provider) {
    Object key = new Object();
    SOFT_PROVIDERS.put(key, provider);
    return () -> SOFT_PROVIDERS.remove(key, provider);
  }

  /** {@link #addSoftProvider} under {@code source}; a second call for the same source replaces the first. */
  public static void contributeShovelable(Id source, BiPredicate<PlayerRef, Id> extra) {
    SOFT_PROVIDERS.put(source, extra);
  }

  /** The hard natural list: stone kin, deepslate, tuff, calcite, sandstone, terracotta, netherrack and the like. */
  public static boolean isNaturalRock(Id type) {
    if (!type.isMinecraft()) {
      return false;
    }
    String path = type.path();
    return NATURAL_ROCK.contains(path) || (path.endsWith("_terracotta") && !path.endsWith("glazed_terracotta"));
  }
}
