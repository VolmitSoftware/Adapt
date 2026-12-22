package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.content.skill.SkillTaming;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Mastery of Tame Health, Tame Damage, Tame Regeneration and Pack Leader Aura: the leader aura passes from pet to
 * pet within reach of each other.
 */
public final class PackStrength {
  public static final Id ID = Id.adapt("taming/pack_strength");
  public static final List<Id> MEMBERS = List.of(TamingHealthBoost.ID, TamingDamage.ID, TamingHealthRegeneration.ID,
      TamingPackLeaderAura.ID);

  private PackStrength() {
  }

  /** The squared blocks the aura of {@code owner} passes between two pets across; 0 without the Mastery. */
  static double reachSquared(Adaptation<?> source, PlayerRef owner) {
    if (!source.mastery(owner, ID) || !(source.getSkill() instanceof SkillTaming taming)) {
      return 0D;
    }
    double reach = Math.max(0D, taming.packStrengthReach());
    return reach * reach;
  }

  /**
   * Whether a pet that takes the aura from another pet at {@code now} starts a new relay: it had none before, or the
   * last one, taken at {@code previous}, has run out after {@code effectMillis}.
   */
  static boolean freshRelay(@Nullable Long previous, long now, long effectMillis) {
    return previous == null || now - previous > effectMillis;
  }

  /** A lead from the pet passing the aura at {@code from} to {@code pet}, and a gold collar closing on {@code pet}. */
  static void relayFx(Adaptation<?> source, LivingRef pet, Vec3 from) {
    double lift = pet.height() * Oathbound.COLLAR_HEIGHT;
    double radius = Math.max(0.2D, pet.width() * 0.55D);
    Fx.cue(source, pet, new FxCue(TamingDeclarations.CUE_PACK_RELAY, FxArgs.builder().vector("from", from.add(0D, lift, 0D))
            .number("lift", lift).number("radius", radius).build()), FxPriority.TRAIL, FxKind.AESTHETIC, null,
        (FxEmitter fx) -> fx.ring(Particles.WAX_ON, radius, 6, lift).sound(Sounds.BLOCK_TRIPWIRE_ATTACH, 0.4F, 1.4F));
  }
}
