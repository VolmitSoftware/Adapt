package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Set;

/** Rift leading Brewing, third ability: a thrown splash potion rebounds off walls before it breaks. */
public final class ReboundSplash extends PairAbility<ReboundSplash.Config> {
  private static final Id CUE = Id.adapt("rift/rebound_splash");

  private static final Set<Id> THROWN_POTIONS = Set.of(Id.minecraft("potion"), Id.minecraft("splash_potion"),
      Id.minecraft("lingering_potion"));
  private static final DataKey<Integer> BOUNCES = RiftPearlRicochets.counter("rift_rebound_splash_bounces");

  public ReboundSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lingering_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, rebounds(level), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(ProjectileHitEvent e) {
    ProjectileRef potion = e.projectile();
    if (e.hitBlock() == null || e.hitFace() == null || e.hitFace().dy() != 0
        || !THROWN_POTIONS.contains(potion.type()) || !(potion.shooter() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, potion.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || RiftPearlRicochets.bounces(e.projectile().data(), BOUNCES) >= rebounds(use.level())) {
      return Outcome.MISSED;
    }
    ProjectileRef potion = e.projectile();
    Loc from = RiftPearlRicochets.offFace(potion, e.hitFace());
    Vec3 reflected = RiftPearlRicochets.reflect(potion.velocity(), e.hitFace());
    if (!RiftPearlRicochets.reboundInPlace(e, from, reflected, BOUNCES)
        && RiftPearlRicochets.rebound(e, use.player(), from, reflected, BOUNCES) == null) {
      return Outcome.MISSED;
    }
    RiftFidelity.tear(this, from, use.player());
    cue(from, FxCue.of(CUE), FxPriority.TRAIL, FxKind.AESTHETIC, use.player(), (FxEmitter cueFx) -> cueFx
        .burst(Particles.SPLASH, 6, 0.15D)
        .particle(Particles.REVERSE_PORTAL, 4, 0, 0.1D, 0, 0.2D, 0.02D));
    return Outcome.INSTANT;
  }

  private int rebounds(int level) {
    return Math.max(0, byLevel(getConfig().reboundsByLevel, level));
  }

  @ConfigDescription("Thrown splash and lingering potions rebound off walls before they break.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Walls a thrown potion rebounds off before it breaks, at levels 1, 2 and 3.", impact = "Higher values let a potion bank around more corners.")
    int[] reboundsByLevel = {1, 1, 2};
  }
}
