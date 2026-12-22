package art.arcane.adapt.bukkit.port;

import art.arcane.adapt.api.world.FallingBlockPort;
import art.arcane.adapt.bukkit.platform.BukkitRefs;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.FallingBlock;

/** Falling blocks through {@link World#spawnFallingBlock}, which leaves the block at the spawn position alone. */
public final class BukkitFallingBlockPort implements FallingBlockPort {
  @Override
  public boolean available() {
    return true;
  }

  @Override
  public EntityRef spawn(Loc at, BlockStateRef state, boolean dropItem, boolean hurtEntities) {
    Location location = at == null ? null : BukkitRefs.location(at);
    World world = location == null ? null : location.getWorld();
    BlockData data = state == null ? null : BukkitRefs.blockData(state);
    if (world == null || data == null) {
      return null;
    }
    FallingBlock falling;
    try {
      falling = world.spawnFallingBlock(location, data);
    } catch (IllegalArgumentException refused) {
      return null;
    }
    if (falling == null || !falling.isValid()) {
      return null;
    }
    falling.setDropItem(dropItem);
    falling.setHurtEntities(hurtEntities);
    return BukkitRefs.entity(falling);
  }
}
