package art.arcane.adapt.api.internal;

import art.arcane.adapt.platform.menu.ChestMenu;
import art.arcane.adapt.platform.menu.MenuHost;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.ApiStatus;

/** The menu host a platform implements: what addons see, plus what only the engine may do. */
@ApiStatus.Internal
public interface HostMenus extends MenuHost {
  /** Closes every open Adapt menu and storage window, running their close callbacks. Called when the server stops. */
  void closeAll();

  /** The vanilla window {@code block}'s container opens as, or null when it opens none or the platform cannot tell. */
  default ContainerWindow containerWindow(BlockRef block) {
    return null;
  }

  /** A vanilla container window by its layout; {@code rows} counts a chest's rows and is 0 for every other shape. */
  record ContainerWindow(Shape shape, int rows) {
    public static final ContainerWindow DISPENSER = new ContainerWindow(Shape.DISPENSER, 0);
    public static final ContainerWindow HOPPER = new ContainerWindow(Shape.HOPPER, 0);
    public static final ContainerWindow STATION = new ContainerWindow(Shape.STATION, 0);

    public ContainerWindow {
      if ((shape == Shape.CHEST) != (rows >= 1 && rows <= ChestMenu.MAX_ROWS) || shape != Shape.CHEST && rows != 0) {
        throw new IllegalArgumentException(shape + " with " + rows + " rows");
      }
    }

    /** The generic chest window of {@code rows}: a chest, large chest, barrel, shulker box or ender chest. */
    public static ContainerWindow chest(int rows) {
      return new ContainerWindow(Shape.CHEST, rows);
    }
  }

  /** Layouts of vanilla container windows. */
  enum Shape {
    /** A generic chest of 1 to 6 rows of 9. */
    CHEST,
    /** The 3 by 3 grid of a dispenser or dropper. */
    DISPENSER,
    /** The row of 5 of a hopper. */
    HOPPER,
    /** Any window with its own art: a furnace, brewing stand, enchanting table, crafting table, anvil and the like. */
    STATION
  }
}
