package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Mastery of Sunder and Cleave: Cleave's extra hits shred armor, and leaving a target at full Sunder stacks makes
 * your axe hit harder for a while.
 */
public final class ArmorBreaker {
  public static final Id ID = Id.adapt("axes/armor_breaker");
  public static final List<Id> MEMBERS = List.of(AxeSunder.ID, AxeCleave.ID);
  private static final Id SCRAPE = Id.minecraft("item.axe.scrape");
  private static final Id IRON_BLOCK = Id.minecraft("iron_block");
  private static final Vec3 SLIVER = new Vec3(0.06D, 0.3D, 0.03D);
  private static final int CLOSE_TICKS = 14;

  private ArmorBreaker() {
  }

  /** Starts or refreshes the bonus of {@code attacker}, in {@code until}, when its stack left the target at full shred. */
  static void shredded(AxeSunder sunder, Map<UUID, Long> until, PlayerRef attacker, int stacks, int maxStacks) {
    if (stacks >= maxStacks && sunder.mastery(attacker, ID)) {
      until.put(attacker.uuid(), System.currentTimeMillis() + sunder.getConfig().masteryArmorBreakerMillis);
    }
  }

  /** What an axe hit of {@code attacker} multiplies its damage by: the bonus while it lasts, otherwise 1. */
  static double multiplier(AxeSunder sunder, Map<UUID, Long> until, PlayerRef attacker) {
    Long end = until.get(attacker.uuid());
    return end != null && end > System.currentTimeMillis() && sunder.mastery(attacker, ID)
        ? 1D + sunder.getConfig().masteryArmorBreakerDamageBonus : 1D;
  }

  /**
   * Marks a hit the bonus made harder on {@code target}: a steel gouge across the face struck from {@code attacker}'s
   * side, with steel slivers that drop to the ground and one scrape.
   */
  static void bite(AxeSunder sunder, PlayerRef attacker, LivingRef target) {
    Vec3 from = attacker.location().position();
    Loc at = AxeShred.struck(target, from);
    Id armor = AxeShred.armor(target);
    FxArgs.Builder args = FxArgs.builder().vector("from", from);
    if (armor != null) {
      args.id("armor", armor);
    }
    Vec3 flat = new Vec3(from.x() - target.location().x(), 0D, from.z() - target.location().z());
    Vec3 out = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
    double drop = target.height() * AxeShred.HEIGHT;
    Fx.cue(sunder, at, new FxCue(AxesDeclarations.CUE_ARMOR_BREAK, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter fallback) -> {
          fallback.particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.12D, 0.05D).sound(SCRAPE, 0.7F, 0.8F);
          AxeShards.blocks(sunder, attacker, at, out, IRON_BLOCK, 2, SLIVER, 0.45D, drop, CLOSE_TICKS);
          AxeShards.pack(sunder, attacker, at, out, PackLook.PLATE, SkillMaterial.AXES_STEEL, 2, SLIVER, 0.45D, drop, 4, 4);
        });
  }
}
