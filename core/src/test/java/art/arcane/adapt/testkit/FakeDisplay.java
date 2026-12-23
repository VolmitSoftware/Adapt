package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.entity.display.ItemDisplayMode;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** A block or item display that remembers the players it was shown to one by one. */
public final class FakeDisplay extends FakeEntity implements BlockDisplayRef, ItemDisplayRef {
  private final Set<UUID> viewers = new HashSet<>();
  private BlockStateRef block;
  private ItemRef item;
  private Transform transform = Transform.IDENTITY;
  private Billboard billboard = Billboard.FIXED;
  private ItemDisplayMode displayMode = ItemDisplayMode.NONE;
  private Brightness brightness;
  private Rgb glowColor;
  private float viewRange = 1F;
  private float shadowRadius;
  private int interpolationDuration;
  private int interpolationDelay;
  private int teleportDuration;
  private boolean visibleByDefault = true;

  private FakeDisplay(String type, Loc location) {
    super(Id.minecraft(type), location);
  }

  static FakeDisplay block(Loc location, BlockStateRef block) {
    FakeDisplay display = new FakeDisplay("block_display", location);
    display.block = block;
    return display;
  }

  static FakeDisplay item(Loc location, ItemRef item) {
    FakeDisplay display = new FakeDisplay("item_display", location);
    display.item = item;
    return display;
  }

  /** The block shown, the item's model when it has its own, else the item. */
  public Id look() {
    if (item == null) {
      return block.type();
    }
    return item.itemModel() == null ? item.type() : item.itemModel();
  }

  public boolean shownTo(PlayerRef player) {
    return viewers.contains(player.uuid());
  }

  void show(PlayerRef player) {
    viewers.add(player.uuid());
  }

  @Override
  public BlockStateRef block() {
    return block;
  }

  @Override
  public void setBlock(BlockStateRef block) {
    this.block = block;
  }

  @Override
  public ItemRef item() {
    return item;
  }

  @Override
  public void setItem(ItemRef item) {
    this.item = item;
  }

  @Override
  public ItemDisplayMode displayMode() {
    return displayMode;
  }

  @Override
  public void setDisplayMode(ItemDisplayMode mode) {
    displayMode = mode;
  }

  @Override
  public Transform transform() {
    return transform;
  }

  @Override
  public void setTransform(Transform transform) {
    this.transform = transform;
  }

  @Override
  public Billboard billboard() {
    return billboard;
  }

  @Override
  public void setBillboard(Billboard billboard) {
    this.billboard = billboard;
  }

  @Override
  public Brightness brightness() {
    return brightness;
  }

  @Override
  public void setBrightness(Brightness brightness) {
    this.brightness = brightness;
  }

  @Override
  public float viewRange() {
    return viewRange;
  }

  @Override
  public void setViewRange(float range) {
    viewRange = range;
  }

  @Override
  public float shadowRadius() {
    return shadowRadius;
  }

  @Override
  public void setShadowRadius(float radius) {
    shadowRadius = radius;
  }

  @Override
  public Rgb glowColorOverride() {
    return glowColor;
  }

  @Override
  public void setGlowColorOverride(Rgb color) {
    glowColor = color;
  }

  @Override
  public int interpolationDuration() {
    return interpolationDuration;
  }

  @Override
  public void setInterpolationDuration(int ticks) {
    interpolationDuration = ticks;
  }

  @Override
  public int interpolationDelay() {
    return interpolationDelay;
  }

  @Override
  public void setInterpolationDelay(int ticks) {
    interpolationDelay = ticks;
  }

  @Override
  public int teleportDuration() {
    return teleportDuration;
  }

  @Override
  public void setTeleportDuration(int ticks) {
    teleportDuration = ticks;
  }

  @Override
  public boolean isVisibleByDefault() {
    return visibleByDefault;
  }

  @Override
  public void setVisibleByDefault(boolean visible) {
    visibleByDefault = visible;
  }
}
