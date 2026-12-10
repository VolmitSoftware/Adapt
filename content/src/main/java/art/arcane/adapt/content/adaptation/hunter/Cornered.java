package art.arcane.adapt.content.adaptation.hunter;

import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.skill.SkillHunter;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The Mastery of Adrenaline, Hunter's Strength, Hunter's Resistance and Hunter's Regen: below a share of max health,
 * the player's own hits fire the Struck boons too.
 */
public final class Cornered {
  public static final Id ID = Id.adapt("hunter/cornered");
  public static final List<Id> MEMBERS = List.of(HunterAdrenaline.ID, HunterStrength.ID, HunterResistance.ID, HunterRegen.ID);

  private Cornered() {
  }

  /** The player whose own melee or projectile hit {@code e} fires {@code boon} as if they were struck, else null. */
  static @Nullable PlayerRef striker(Adaptation<?> boon, EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = boon.resolveAttackContext(e);
    Adaptation.ProjectileContext shot = attack == null ? boon.resolveProjectileContext(e) : null;
    PlayerRef p = attack != null ? attack.attacker() : shot != null ? shot.attacker() : null;
    return p != null && boon.mastery(p, ID) && boon.getSkill() instanceof SkillHunter hunter
        && p.health() < p.maxHealth() * hunter.corneredHealth() ? p : null;
  }
}
