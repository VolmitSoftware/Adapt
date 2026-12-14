package art.arcane.adapt.client.protocol;

import art.arcane.adapt.client.protocol.fidelity.FidelityProtocol;

/** Channel, version and capability bits of the optional Adapt client protocol. */
public final class ClientProtocol {
  public static final String NAMESPACE = "adapt";
  public static final String PATH = "ui";
  public static final String CHANNEL = NAMESPACE + ":" + PATH;
  /**
   * The one wire version this codec speaks; version 3 sends enums by name, version 4 carries the player-wide
   * preferences in the catalog and their values under {@code PreferenceOwner.PLAYER}, version 5 sends the items a recipe
   * slot also takes and no tool ingredients, version 6 carries the server tier and build stamps in the hello and
   * accept, version 7 carries each adaptation's usage line, version 8 adds the INCOMPATIBLE and DENIED candidate
   * states and reads a candidate state it does not know as INCOMPATIBLE, version 9 carries each skill line's
   * masterwork state and the catalog's masterwork rules and takes {@link ClientFrame.Masterwork}, version 10 carries
   * each skill's masterwork groups, version 12 carries a skin's title-line note and what a masterwork adds to each
   * adaptation; version 11 was never released and is served as version 10. Version 13 carries each masterwork group's
   * perk and the stat lines of an adaptation's levels past its max, and takes {@link Route.Masterwork} and
   * {@link ClientFrame.Unmasterwork}. Version 14 carries each skill's Masteries and capstone, their costs and the ones
   * a player bought, and takes {@link ClientFrame.BuyMastery}; it no longer carries masterwork groups. Version 15
   * carries the label of a Mastery's own menu and takes {@link ClientFrame.OpenMastery}. Version 16 adds an optional
   * translatable component to {@link ServerFrame.HudPublish}. Version 17 carries a skin's data entries. Version 18
   * clients read {@code FxFrame.EntityTween} on the fx channel.
   */
  public static final int VERSION = 18;
  /**
   * The oldest wire version this codec still serves: such a session gets every frame in that version's form and no
   * masterwork state.
   */
  public static final int MIN_VERSION = 8;
  /** The first wire version that carries masterwork state and takes {@link ClientFrame.Masterwork}. */
  public static final int MASTERWORK_VERSION = 9;
  /** The first wire version with a masterwork group list and group refunds; both are sent empty before {@link #MASTERIES_VERSION}. */
  public static final int MASTERWORK_GROUPS_VERSION = 10;
  /** The first wire version that carries a skin's note; older sessions draw skins without it. */
  public static final int SKIN_NOTE_VERSION = 12;
  /** The first wire version that carries what a masterwork adds to each adaptation of a skill. */
  public static final int MASTERWORK_GAINS_VERSION = 12;
  /**
   * The first wire version with the masterwork page: {@link Route.Masterwork}, {@link ClientFrame.Unmasterwork}, each
   * group's perk and the stat lines past an adaptation's max level.
   */
  public static final int MASTERWORK_PAGE_VERSION = 13;
  /** The first wire version with Masteries and capstones: older sessions see none and cannot buy them. */
  public static final int MASTERIES_VERSION = 14;
  /** The first wire version that carries a Mastery's menu label and takes {@link ClientFrame.OpenMastery}. */
  public static final int MASTERY_MENU_VERSION = 15;
  /** The first wire version that can carry a structured HUD notice alongside its legacy text. */
  public static final int HUD_COMPONENT_VERSION = 16;
  /** The first wire version that carries a skin's data entries; older sessions draw skins without them. */
  public static final int SKIN_DATA_VERSION = 17;
  /** The first wire version whose client draws {@code FxFrame.EntityTween}; older sessions see the stepped scale. */
  public static final int ENTITY_TWEEN_VERSION = 18;

  public static final int SCREENS = 1;
  public static final int PANEL = 1 << 1;
  public static final int HUD = 1 << 2;
  public static final int TOASTS = 1 << 3;
  public static final int ITEMS = 1 << 4;
  public static final int INSIGHT = 1 << 5;
  /** The client reports its jump key ({@link ClientFrame.JumpKey}); only served where the server sees no jump input. */
  public static final int JUMPS = 1 << 6;
  /**
   * The server says which skill pages offer Mutate ({@link ServerFrame.MutateOffers}) and the client asks to start one
   * ({@link ClientFrame.Mutate}). Needs {@link #PANEL}, since the server answers with its menus.
   */
  public static final int MUTATE = 1 << 7;
  /**
   * The server lists the originals each mutated skill keeps ({@link ServerFrame.MutationKept}) instead of appending
   * them to the skill's description.
   */
  public static final int KEPT = 1 << 8;
  /** The server lists the mutation tools each adaptation hands out ({@link ServerFrame.MutationTools}). */
  public static final int TOOLS = 1 << 9;
  /**
   * Mutate opens the client's own spread ({@link Route.Mutate}), which asks for previews and confirms with
   * {@link ClientFrame.MutationRequest} and is answered with {@link ServerFrame.MutationSpread}. Needs {@link #MUTATE};
   * without it the server answers Mutate with its menus.
   */
  public static final int MUTATE_SPREAD = 1 << 10;
  /** The server says how each skill the player sees earns XP ({@link ServerFrame.XpGuides}). */
  public static final int XP_GUIDE = 1 << 11;
  /**
   * The server lists what the player spends knowledge and power on and whether inactive skills may show
   * ({@link ServerFrame.Spending}).
   */
  public static final int SPENDING = 1 << 12;
  /**
   * The client may ask to undo a mutation ({@link ClientFrame.Unmutate}); the server accepts it only from a player in
   * debug mode or with the admin permission.
   */
  public static final int UNMUTATE = 1 << 13;
  /** Toasts may name their skill and be signatures ({@link ServerFrame.Toast}); needs {@link #TOASTS}. */
  public static final int SKILL_TOASTS = 1 << 14;
  /** The server names each skill's adaptation groups ({@link ServerFrame.GroupLabels}). */
  public static final int GROUP_LABELS = 1 << 15;
  /** The server names adaptations as their own skill's pages show them ({@link ServerFrame.ShortNames}). */
  public static final int SHORT_NAMES = 1 << 16;
  /** The server lists the recipes each adaptation unlocks ({@link ServerFrame.AdaptationRecipes}). */
  public static final int RECIPES = 1 << 17;
  /**
   * The server lists the art it holds ({@link ServerFrame.AssetManifest}), the client asks for the files it lacks
   * ({@link ClientFrame.AssetRequest}) and the server sends each one ({@link ServerFrame.Asset}).
   */
  public static final int ASSETS = 1 << 18;
  /**
   * Skinned chests ({@link ServerFrame.SkinOpen}, {@link ServerFrame.SkinUpdate}, {@link ClientFrame.SkinInput}): the
   * client draws a menu's {@code MenuSkin} over the real container it opens next.
   */
  public static final int SKINS = 1 << 19;
  /**
   * Panel frames carry a {@link PanelDress}: the skill whose theme dresses the menu and the bars of its entries
   * ({@link FrameCodec#S2C_PANEL_OPEN_DRESSED}, {@link FrameCodec#S2C_PANEL_UPDATE_DRESSED}). Needs {@link #PANEL}.
   */
  public static final int THEMED_PANEL = 1 << 20;
  /** The server lists each skill's guide pages ({@link ServerFrame.SkillGuides}). */
  public static final int GUIDES = 1 << 21;
  /** The Mutate lead pick opens the client's own page ({@link Route.MutateLeads}). Needs {@link #MUTATE_SPREAD}. */
  public static final int MUTATE_LEADS = 1 << 30;
  /** Every bit this codec knows: the UI bits above and the fidelity bits 22 to 29 of {@link FidelityProtocol}. */
  public static final int ALL = SCREENS | PANEL | HUD | TOASTS | ITEMS | INSIGHT | JUMPS | MUTATE | KEPT | TOOLS | MUTATE_SPREAD
      | XP_GUIDE | SPENDING | UNMUTATE | SKILL_TOASTS | GROUP_LABELS | SHORT_NAMES | RECIPES | ASSETS | SKINS | THEMED_PANEL
      | GUIDES | MUTATE_LEADS | FidelityProtocol.MODDED_TIER;

  private ClientProtocol() {
  }
}
