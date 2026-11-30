package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.content.adaptation.tragoul.TragoulNova;
import art.arcane.adapt.content.mutation.signature.SignatureBench;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.FinalDamage;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Kills and blood nova hits as the bench player's Corpse Explosion lands them. */
final class NovaTestKit {
  private NovaTestKit() {
  }

  static EntityDeathEvent kill(SignatureBench bench, LivingRef victim) {
    victim.setHealth(0D);
    return bench.adapt.post(new EntityDeathEvent(victim, bench.player, bench.player, bench.player,
        DamageCause.ENTITY_ATTACK, List.of(), 0));
  }

  /** Stamps {@code victim} as the nova does and lands the nova's hit on it. */
  static EntityDamageByEntityEvent novaHit(SignatureBench bench, LivingRef victim, double damage) {
    victim.data().set(TragoulNova.NOVA_KEY, System.currentTimeMillis());
    return bench.adapt.post(new EntityDamageByEntityEvent(victim, bench.player, bench.player, DamageCause.ENTITY_ATTACK,
        Id.minecraft("player_attack"), damage, false, FinalDamage.IDENTITY));
  }
}
