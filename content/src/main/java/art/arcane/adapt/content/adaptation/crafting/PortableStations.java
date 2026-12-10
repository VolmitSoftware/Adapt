package art.arcane.adapt.content.adaptation.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.WindowLook;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

/** Opens a workstation without placing it, as Portable Tables does, leaving the effects to the owner. */
public final class PortableStations {
  private static final long MILLIS_PER_TICK = 50L;
  private static final String TITLE = "adapt.window.";

  private final Adaptation<?> owner;

  public PortableStations(Adaptation<?> owner) {
    this.owner = owner;
  }

  /** What the owner shows when a station is refused for hunger or opens. */
  public interface Feedback {
    void hungry(PlayerRef p, Loc handTip);

    void opened(PlayerRef p, Loc handTip);
  }

  public static CraftingStation station(Id type) {
    if (!type.isMinecraft()) {
      return null;
    }
    return switch (type.path()) {
      case "crafting_table" -> CraftingStation.WORKBENCH;
      case "grindstone" -> CraftingStation.GRINDSTONE;
      case "anvil", "chipped_anvil", "damaged_anvil" -> CraftingStation.ANVIL;
      case "stonecutter" -> CraftingStation.STONECUTTER;
      case "cartography_table" -> CraftingStation.CARTOGRAPHY;
      case "loom" -> CraftingStation.LOOM;
      default -> null;
    };
  }

  /**
   * Opens {@code station}, taking {@code hungerCost} food and putting {@code item} on a {@code cooldownTicks} cooldown.
   * Returns false when the player is too hungry.
   */
  public boolean open(PlayerRef p, Id item, CraftingStation station, int cooldownTicks, int hungerCost, Feedback feedback) {
    Loc handTip = p.eyeLocation().add(p.location().direction().multiply(0.8D));
    if (hungerCost > 0 && p.foodLevel() < hungerCost) {
      feedback.hungry(p, handTip);
      return false;
    }

    if (hungerCost > 0) {
      p.setFoodLevel(Math.max(0, p.foodLevel() - hungerCost));
    }

    p.setCooldown(item, cooldownTicks);
    HudStatus.cooldown(p, owner, cooldownTicks * MILLIS_PER_TICK);
    feedback.opened(p, handTip);
    openWindow(owner, p, station);
    return true;
  }

  /**
   * Opens {@code station} without its block under its localized Adapt title, dressed in {@code owner}'s skill kit; false
   * when nothing opened.
   */
  public static boolean openWindow(Adaptation<?> owner, PlayerRef p, CraftingStation station) {
    Id item = item(station);
    return openWindow(owner, p, station, Text.key(TITLE + item.path()).resolve(p));
  }

  /** Opens {@code station} as {@link #openWindow(Adaptation, PlayerRef, CraftingStation)} does, under {@code title}. */
  public static boolean openWindow(Adaptation<?> owner, PlayerRef p, CraftingStation station, String title) {
    return openWindow(owner, p, station, title, null);
  }

  /** Opens a standalone station with the source block's distance in the native header. */
  public static boolean openWindow(Adaptation<?> owner, PlayerRef p, CraftingStation station, String title, BlockRef source) {
    String kit = owner.getSkillId().path();
    return AdaptApi.platform().menus().openStation(p, station, title, new WindowLook(kit + ":station", kit, item(station)), source);
  }

  /** The block item of {@code station}. */
  public static Id item(CraftingStation station) {
    return Id.minecraft(switch (station) {
      case GRINDSTONE -> "grindstone";
      case ANVIL -> "anvil";
      case STONECUTTER -> "stonecutter";
      case CARTOGRAPHY -> "cartography_table";
      case LOOM -> "loom";
      default -> "crafting_table";
    });
  }
}
