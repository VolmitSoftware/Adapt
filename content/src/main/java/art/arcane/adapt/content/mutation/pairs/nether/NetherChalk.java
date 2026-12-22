package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.content.ContentComponent;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.upgraded.MasterBuilder;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/**
 * What the Nether and Architect abilities share: the chalk fill gesture as Master Builder reads it, for an off hand
 * that holds no block Master Builder would lay (a pickaxe, or nothing), and their resource pack glow.
 */
final class NetherChalk {
  private static final double PACK_REACH = 32D;

  private NetherChalk() {
  }

  /** A main-hand right click made with the chalk fill binding held. */
  static boolean fillClick(PlayerInteractEvent e) {
    if (e.hand() != Hand.MAIN_HAND
        || (e.action() != InteractAction.RIGHT_CLICK_AIR && e.action() != InteractAction.RIGHT_CLICK_BLOCK)) {
      return false;
    }
    PlayerRef player = e.player();
    return BindingRoute.vanilla(player, ArchitectDeclarations.BIND_CHALK_FILL) ? player.isSneaking()
        : BindingRoute.down(player, ArchitectDeclarations.BIND_CHALK_FILL);
  }

  /** Whether the player can run chalk fills at all. */
  static boolean masterBuilder(PlayerRef player) {
    MasterBuilder builder = ArchitectBuilds.find(MasterBuilder.ID, MasterBuilder.class);
    return builder != null && builder.getActiveLevel(player) > 0;
  }

  /** Pack tier: a {@code look} glow {@code size} blocks across at {@code at}, growing in and fading over {@code ticks}. */
  static void packGlow(ContentComponent owner, Loc at, PlayerRef cause, PackLook look, Rgb tint, double size, int ticks) {
    PackScene scene = PackScene.open(owner, at, PACK_REACH, ticks, FxKind.AESTHETIC, cause, 0.4D);
    if (scene == null) {
      return;
    }
    scene.part(look, tint, Vec3.ZERO, new Vec3(size, size, size), Quat.IDENTITY, 0D);
    scene.start(3, ticks);
    scene.later(Math.max(1, ticks - 5), () -> scene.end(5, 0.2D));
  }
}
