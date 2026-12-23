package art.arcane.adapt.testkit;

import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.viewer.ViewerHost;
import art.arcane.adapt.platform.viewer.VirtualPlayer;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Viewer host that does nothing but note on each {@link FakeDisplay} which players it was shown to. */
public final class FakeViewers implements ViewerHost {
  @Override
  public void showEntity(PlayerRef viewer, EntityRef entity) {
    if (entity instanceof FakeDisplay display) {
      display.show(viewer);
    }
  }

  @Override
  public void hideEntity(PlayerRef viewer, EntityRef entity) {
  }

  @Override
  public boolean canSee(PlayerRef viewer, EntityRef entity) {
    return false;
  }

  @Override
  public void setGlow(PlayerRef viewer, EntityRef entity, GlowColor color) {
  }

  @Override
  public void clearGlow(PlayerRef viewer, int entityId) {
  }

  @Override
  public void sendEquipment(PlayerRef viewer, EntityRef entity, Map<EquipmentSlot, ItemRef> items) {
  }

  @Override
  public VirtualPlayer createVirtualPlayer(PlayerRef skinSource, Loc location, int skinLayerMask) {
    return null;
  }

  @Override
  public void setVisibleByDefault(EntityRef entity, boolean visible) {
  }

  @Override
  public Collection<PlayerRef> trackingPlayers(EntityRef entity) {
    return List.of();
  }

  @Override
  public Collection<PlayerRef> chunkViewers(WorldRef world, int chunkX, int chunkZ) {
    return List.of();
  }
}
