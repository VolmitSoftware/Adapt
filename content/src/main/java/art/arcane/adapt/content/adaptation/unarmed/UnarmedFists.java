package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

/** The soft-block rule shared by Iron Fists and Titan Fists, and the fist damage the pairs read. */
public final class UnarmedFists {
  private UnarmedFists() {
  }

  /** A block bare hands can break: breakable and no harder than {@code maxHardness}. */
  public static boolean isSoftBlock(BlockRef block, double maxHardness) {
    float hardness = AdaptApi.platform().host().items().blockHardness(block.type());
    return hardness >= 0 && hardness <= maxHardness;
  }

  /**
   * What one bare-hand punch of {@code p} deals: Titan Fists' damage when it is learned, otherwise the fist plus
   * Unarmed Power's share and Iron Fists' flat bonus. Armor and the attack cooldown are not read; 0 when the player
   * has no fist damage.
   */
  public static double punchDamage(PlayerRef p) {
    double fist = p.attributeBase(Attributes.ATTACK_DAMAGE);
    if (Double.isNaN(fist)) {
      return 0D;
    }
    double titan = adaptation(TitanFists.ID) instanceof TitanFists upgrade ? upgrade.punchDamage(p) : 0D;
    if (titan > 0D) {
      return titan;
    }
    double power = adaptation(UnarmedPower.ID) instanceof UnarmedPower unarmedPower ? unarmedPower.bonusDamage(p) : 0D;
    return fist + power + ironBonus(p);
  }

  /** Iron Fists' flat bonus as its own hit handler adds it: learned, both hands bare and its combat toggle on. */
  private static double ironBonus(PlayerRef p) {
    if (!(adaptation(UnarmedIronFists.ID) instanceof UnarmedIronFists iron) || !iron.isEnabled()
        || !UnarmedHands.bare(p) || !iron.preferenceEnabled(p, UnarmedPreferences.COMBAT)) {
      return 0D;
    }
    int level = iron.getActiveLevel(p);
    return level <= 0 ? 0D : iron.getConfig().damageBase + (iron.getLevelPercent(level) * iron.getConfig().damageFactor);
  }

  private static @Nullable Adaptation<?> adaptation(Id id) {
    return AdaptApi.content().adaptation(id).orElse(null);
  }
}
