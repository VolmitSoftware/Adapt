package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.ranged.RangedRicochetBolt;
import art.arcane.adapt.content.adaptation.rift.RiftPearlBounce;
import art.arcane.adapt.content.adaptation.rift.RiftPearlRebound;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Rift leading Ranged, third ability: with Ricochet Bolt learned, a thrown pearl banks off more blocks after Pearl
 * Rebound's bounce, keeping its speed each time.
 */
public final class BankedPearl extends PairAbility<BankedPearl.Config> {
  private static final DataKey<Integer> BANKED = RiftPearlRicochets.counter("rift_banked_pearl_bounces");

  public BankedPearl(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("slime_ball"));
    requires(RangedRicochetBolt.ID);
    RiftPearlBounce.contributeBounces(getId(), (PlayerRef player) -> {
      int level = getActiveLevel(player);
      return level > 0 && ricochetLearned(player) ? extra(level) : 0;
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + extra(level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = RiftPearlRicochets.pearlThrower(e);
    if (player != null && getActiveLevel(player) > 0 && ricochetLearned(player)) {
      fire(player, null, e.projectile().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || RiftPearlRicochets.bounces(e.projectile().data(), BANKED) >= extra(use.level())) {
      return Outcome.MISSED;
    }
    ProjectileRef pearl = e.projectile();
    Loc from = RiftPearlRicochets.offFace(pearl, e.hitFace());
    if (RiftPearlRicochets.rebound(e, use.player(), from, RiftPearlRicochets.reflect(pearl.velocity(), e.hitFace()),
        BANKED) == null) {
      return Outcome.MISSED;
    }
    RiftPearlRebound.bounceFx(this, use.player(), from);
    return Outcome.INSTANT;
  }

  private static boolean ricochetLearned(PlayerRef player) {
    RangedRicochetBolt ricochet = PairAbility.owned(RangedRicochetBolt.ID, RangedRicochetBolt.class);
    return ricochet != null && Mutations.level(ricochet, (Adaptation<?> adaptation) -> adaptation.getLevel(player)) > 0;
  }

  private int extra(int level) {
    return Math.max(0, byLevel(getConfig().extraReboundsByLevel, level));
  }

  @ConfigDescription("With Ricochet Bolt learned, thrown pearls rebound more times and keep their speed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rebounds added to a thrown pearl at levels 1, 2 and 3.", impact = "Higher values let a pearl bank off more walls.")
    int[] extraReboundsByLevel = {1, 1, 2};
  }
}
