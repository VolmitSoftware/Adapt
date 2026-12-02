package art.arcane.adapt.bukkit.platform;

import art.arcane.adapt.platform.EngineFeature;

/** Engine features of the servers this jar is built for, apart from bundles, which are probed in the item registry. */
final class BukkitEngineFeatures {
  private BukkitEngineFeatures() {
  }

  static boolean supports(EngineFeature feature) {
    return switch (feature) {
      case ITEM_DATA_COMPONENTS -> BukkitRegistries.hasDataComponents();
      case BUNDLES, DATA_DRIVEN_ENCHANTMENTS, DISPLAY_TELEPORT_INTERPOLATION, TICK_RATE_MANAGER, ITEM_STACK_LIMITS, ITEM_MODEL,
          ITEM_COOLDOWN_GROUPS, PLAYER_INPUT -> true;
      case BLOCK_TICK_ACCELERATION, ENTITY_TICK_SCALING, CLIENT_PREDICTED_MOTION, REAL_HOLDS, REGISTERED_CONTENT,
          KEY_BINDINGS, GRAVITY_FRAMES, PLAYER_SURFACES -> false;
    };
  }
}
