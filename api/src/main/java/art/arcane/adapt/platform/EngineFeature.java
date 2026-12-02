package art.arcane.adapt.platform;

import org.jetbrains.annotations.ApiStatus;

/**
 * Engine mechanics that exist only on some Minecraft versions and have no registry entry of their own. Content
 * (items, entities, attributes, effects, enchantments) is checked through {@link RegistryLookup#exists} instead.
 * A {@code switch} over this enum needs a default branch: minor releases add constants.
 */
@ApiStatus.AvailableSince("1.0.0")
public enum EngineFeature {
  /** Item data components instead of the NBT tag (1.20.5+). */
  ITEM_DATA_COMPONENTS,
  /** Enchantments loaded from data packs (1.21+). */
  DATA_DRIVEN_ENCHANTMENTS,
  /** Display entities interpolate teleports ({@code teleport_duration}, 1.20.2+). */
  DISPLAY_TELEPORT_INTERPOLATION,
  /** Server tick rate manager: {@code /tick}, freezing and stepping (1.20.3+). */
  TICK_RATE_MANAGER,
  /** Bundles usable without an experimental data pack (1.21.2+). */
  BUNDLES,
  /** Max stack size and max durability set per item stack ({@code max_stack_size}, {@code max_damage}, 1.20.5+). */
  ITEM_STACK_LIMITS,
  /** Item model set per item stack ({@code item_model}, 1.21.2+). */
  ITEM_MODEL,
  /** Cooldown groups set per item stack ({@code use_cooldown}, 1.21.2+); before that a cooldown covers an item type. */
  ITEM_COOLDOWN_GROUPS,
  /**
   * The client reports its movement keys, jump and sprint included, in the player input packet (1.21.2+). Without it
   * horizontal input is inferred from velocity, and a mid-air jump press is seen through the Adapt client's jump key
   * reports ({@code ReportedJumps}) or else as a flight request
   * ({@code MidairJumps}).
   */
  PLAYER_INPUT,
  /** Block entities and random-ticking blocks can be given extra ticks ({@code TimePort.accelerate}). */
  @ApiStatus.Experimental
  BLOCK_TICK_ACCELERATION,
  /** Entities can tick faster, slower or not at all ({@code TimePort.scale}). */
  @ApiStatus.Experimental
  ENTITY_TICK_SCALING,
  /** Movement kernels run on the client and are validated on the server ({@code MotionPort}). */
  @ApiStatus.Experimental
  CLIENT_PREDICTED_MOTION,
  /** Creatures and blocks can be held at the hand and thrown ({@code HoldPort}). */
  @ApiStatus.Experimental
  REAL_HOLDS,
  /** Declared items, blocks, entity styles, effects and potions are registered game content. */
  @ApiStatus.Experimental
  REGISTERED_CONTENT,
  /** Declared bindings are key mappings on the client and reach the server as key edges ({@code BindingPort}). */
  @ApiStatus.Experimental
  KEY_BINDINGS,
  /** A player's gravity can turn onto a wall or ceiling ({@code GravityPort}). */
  @ApiStatus.Experimental
  GRAVITY_FRAMES,
  /** A fluid or gap can be solid underfoot for one player ({@code SurfacePort}). */
  @ApiStatus.Experimental
  PLAYER_SURFACES
}
