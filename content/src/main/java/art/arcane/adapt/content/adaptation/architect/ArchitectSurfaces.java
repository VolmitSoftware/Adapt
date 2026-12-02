package art.arcane.adapt.content.adaptation.architect;

import art.arcane.adapt.api.world.Surface;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.BlockPos;
import art.arcane.adapt.platform.value.Id;

import java.util.Optional;

/**
 * The cells of foundation a player stands on before the block update reaches them: one player surface per owner,
 * holding every cell they raised. Does nothing where player surfaces are unavailable.
 */
public final class ArchitectSurfaces {
  public static final Id KEY = Id.adapt("architect/foundation");

  private ArchitectSurfaces() {
  }

  public static void add(PlayerRef player, BlockPos cell) {
    SurfacePort port = SurfacePort.current();
    if (!port.available()) {
      return;
    }
    Optional<Surface> held = port.of(player, KEY).filter(Surface::active);
    Optional<Surface> surface = held.isPresent() ? held
        : port.grant(player, new SurfaceSpec(KEY, SurfaceSpec.Medium.CELLS, 0.0D, 0));
    surface.ifPresent((Surface found) -> found.add(cell));
  }

  public static void remove(PlayerRef player, BlockPos cell) {
    SurfacePort port = SurfacePort.current();
    if (port.available()) {
      port.of(player, KEY).ifPresent((Surface found) -> found.remove(cell));
    }
  }
}
