package art.arcane.adapt.content.protector;

import art.arcane.adapt.util.common.plugin.ProtectionEventProbe;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * The server's own protection, registered as the protector {@code claims} like its modded counterpart: adventure
 * mode, the world PVP rule, and probe break and place events so every protection plugin can veto, including the
 * ones Adapt has no dedicated protector for. Admins switch it per adaptation by name like any protector.
 */
public final class BukkitClaimsProtector extends BukkitProtector {
  public static final String NAME = "claims";

  @Override
  public String name() {
    return NAME;
  }

  @Override
  public boolean enabledByDefault() {
    return true;
  }

  @Override
  protected boolean canBlockBreak(Player player, Location blockLocation) {
    return player.getGameMode() != GameMode.ADVENTURE
        && ProtectionEventProbe.attemptBlockBreakProbe(player, blockLocation.getBlock());
  }

  @Override
  protected boolean canBlockPlace(Player player, Location blockLocation) {
    return player.getGameMode() != GameMode.ADVENTURE
        && ProtectionEventProbe.attemptBlockPlaceProbe(player, blockLocation.getBlock());
  }

  @Override
  protected boolean canPVP(Player player, Location victimLocation) {
    World world = victimLocation.getWorld();
    return world == null || world.getPVP();
  }
}
