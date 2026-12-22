package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;

/**
 * The Mastery of Throwing Axe and Shield Splitter: a thrown axe that splits a raised shield also deals Shield Splitter's
 * bonus damage, which a thrown axe otherwise leaves to a swing.
 */
public final class Hurler {
  public static final Id ID = Id.adapt("axes/hurler");
  public static final List<Id> MEMBERS = List.of(AxeThrowingAxe.ID, AxeShieldSplitter.ID);
  private static final Id STRIPPED_OAK_LOG = Id.minecraft("stripped_oak_log");
  private static final Vec3 SPLINTER = new Vec3(0.125D, 0.0625D, 0.25D);

  private Hurler() {
  }

  /** Whether a thrown axe of {@code player} that splits a shield deals Shield Splitter's bonus damage. */
  static boolean bonus(AxeShieldSplitter splitter, PlayerRef player) {
    return splitter.mastery(player, ID);
  }

  /**
   * Marks a thrown axe of {@code thrower} that split {@code target}'s shield for the bonus: bark splinters driven out
   * behind the shield along the throw, landing on the ground beyond the target. Silent; the split is heard.
   */
  static void bite(AxeShieldSplitter splitter, PlayerRef thrower, LivingRef target) {
    Vec3 flat = new Vec3(target.location().x() - thrower.location().x(), 0D, target.location().z() - thrower.location().z());
    Vec3 along = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
    Loc at = target.location().add(0D, target.height() * AxeShred.HEIGHT, 0D);
    double drop = target.height() * AxeShred.HEIGHT;
    Fx.cue(splitter, at, new FxCue(AxesDeclarations.CUE_HURLER_BITE, FxArgs.builder().vector("direction", along).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, thrower, (FxEmitter fallback) -> {
          Loc behind = at.add(along.multiply(0.3D));
          AxeShards.blocks(splitter, thrower, behind, along, STRIPPED_OAK_LOG, 3, SPLINTER, 0.9D, drop, 16);
          AxeShards.pack(splitter, thrower, behind, along, PackLook.SHARD, SkillMaterial.AXES_BARK, 3, SPLINTER, 0.9D, drop, 4, 6);
        });
  }
}
