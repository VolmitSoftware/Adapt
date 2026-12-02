package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Hunter leading Excavation, second ability: hits you make from a shaft, with your head below the ground, land
 * several Apex Predator stacks at once, and kills from there count as clean trophy kills.
 */
public final class AmbushShaft extends PairAbility<AmbushShaft.Config> {
  public AmbushShaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && HunterKit.apex(attack.attacker()) != null && inShaft(attack.attacker())) {
      fire(attack.attacker(), null, null, false, attack.target());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && !(victim instanceof PlayerRef) && getActiveLevel(killer) > 0 && inShaft(killer)
        && HunterKit.stalkers(killer) != null && !HunterKit.cleanKill(e, killer)) {
      fire(killer, null, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    EntityDeathEvent death = context(EntityDeathEvent.class);
    if (death != null) {
      return HunterKit.trophyRoll(death, player, 1D, 1D) ? Outcome.INSTANT : Outcome.MISSED;
    }
    EntityRef target = context(EntityRef.class);
    ApexPredator apex = HunterKit.apex(player);
    if (target == null || apex == null) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    int stacks = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), now);
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    if (stacks <= 0 || stacks >= cap) {
      return Outcome.MISSED;
    }
    int ramped = Math.min(cap, stacks + byLevel(getConfig().stacksByLevel, use.level()) - 1);
    apex.ramps.set(player.uuid(), target.uuid(), ramped, now);
    apex.reticle(player, target, ramped);
    return Outcome.INSTANT;
  }

  /** Whether the player's head is below the ground: a solid block stands above it within a few blocks. */
  boolean inShaft(PlayerRef player) {
    Loc eye = player.eyeLocation();
    for (int up = 1; up <= getConfig().coverDepth; up++) {
      if (player.world().blockAt(eye.add(0D, up, 0D)).isSolid()) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Hits from a shaft land several Apex Predator stacks at once; kills from there are clean.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ramp stacks a shaft hit lands at levels 1, 2 and 3.", impact = "Higher values ramp much faster from below.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "How far above your head ground counts as cover, in blocks.", impact = "Higher values count deeper shafts.")
    int coverDepth = 3;
  }
}
