package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/** Unarmed leading Blocking, second ability: a Shockwave Clap shoves through raised shields and knocks them down. */
public final class ShieldCrackerClap extends ClapAbility<ShieldCrackerClap.Config> {
  public ShieldCrackerClap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shieldDownTicksByLevel, level) * 50D, 1), 1);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    List<LivingRef> blockers = new ArrayList<>();
    for (LivingRef living : inCone(player)) {
      if (raisesShield(living)) {
        blockers.add(living);
      }
    }
    if (blockers.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().shieldDownTicksByLevel, use.level());
    for (LivingRef blocker : blockers) {
      if (blocker instanceof PlayerRef shielded) {
        shielded.setCooldown(BlockingShields.SHIELD, Math.max(shielded.cooldownTicks(BlockingShields.SHIELD), ticks));
      }
      blocker.stopUsingItem();
      fx(blocker, FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ITEM_SHIELD_BREAK, 0.9F, 0.8F);
    }
    release(player, 0D);
    return Outcome.INSTANT;
  }

  static boolean raisesShield(LivingRef living) {
    if (living instanceof PlayerRef shielded) {
      return shielded.isBlocking();
    }
    return living.isHandRaised() && ItemKinds.isShield(living.activeItem());
  }

  @ConfigDescription("A Shockwave Clap shoves through raised shields and knocks them out of use.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Ticks a clapped shield stays down at levels 1, 2 and 3.", impact = "Higher values keep shields useless longer.")
    int[] shieldDownTicksByLevel = {40, 60, 80};
  }
}
