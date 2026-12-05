package art.arcane.adapt.client.server.panel;

import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.menu.MenuSkin;
import art.arcane.adapt.platform.menu.StorageView;

import java.util.Objects;

/**
 * A storage window opened plain under an announced skin. It is the window it wraps in every respect but
 * {@link #reskin}, which sends the changed skin under the announced skin id while the window is open.
 */
final class SkinnedStorage implements StorageView {
  private final SkinnedChests skins;
  private final PlayerRef viewer;
  private final int skinId;
  private final int rows;
  private MenuSkin shown;
  private StorageView window;

  SkinnedStorage(SkinnedChests skins, PlayerRef viewer, int skinId, int rows, MenuSkin shown) {
    this.skins = Objects.requireNonNull(skins, "skins");
    this.viewer = Objects.requireNonNull(viewer, "viewer");
    this.skinId = skinId;
    this.rows = rows;
    this.shown = Objects.requireNonNull(shown, "shown");
  }

  void bind(StorageView opened) {
    window = Objects.requireNonNull(opened, "opened");
  }

  boolean wraps(StorageView view) {
    return window == view;
  }

  @Override
  public PlayerRef viewer() {
    return viewer;
  }

  @Override
  public InventoryRef inventory() {
    return window.inventory();
  }

  @Override
  public int size() {
    return window.size();
  }

  @Override
  public boolean isOpen() {
    return window.isOpen();
  }

  @Override
  public void close() {
    window.close();
  }

  @Override
  public void reskin(MenuSkin skin) {
    Objects.requireNonNull(skin, "skin");
    if (skin.equals(shown) || !window.isOpen()) {
      return;
    }
    shown = skin;
    skins.reannounce(viewer, skinId, rows, skin);
  }
}
