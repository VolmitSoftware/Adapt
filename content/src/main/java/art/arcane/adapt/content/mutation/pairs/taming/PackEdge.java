package art.arcane.adapt.content.mutation.pairs.taming;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeCleave;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Axes, second ability: when one of your pets lands a kill, your next axe hit within a short window
 * cleaves one more creature beside the one you strike.
 */
public final class PackEdge extends PairAbility<PackEdge.Config> {
  private final Map<UUID, Long> readyUntil = playerState();

  public PackEdge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"));
    requires(AxeCleave.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner != null && getActiveLevel(owner) > 0 && PetEvents.level(AxeCleave.ID, owner) > 0) {
      long window = byLevel(getConfig().windowMillisByLevel, getActiveLevel(owner));
      readyUntil.put(owner.uuid(), System.currentTimeMillis() + window);
      GuardFx.layer(owner, LayerSpec.of(TamingDeclarations.LAYER_EDGE).forTicks((int) (window / 50L)));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)
        || !(e.entity() instanceof LivingRef struck) || !ItemKinds.isAxe(player.inventory().mainHand())) {
      return;
    }
    Long until = readyUntil.get(player.uuid());
    if (until == null || until < System.currentTimeMillis() || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef extra = nextVictim(player, struck);
    if (extra != null) {
      readyUntil.remove(player.uuid());
      fire(player, extra, extra.location(), false, e);
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    readyUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef extra = use.target();
    if (e == null || extra == null || extra.isDead()) {
      return Outcome.MISSED;
    }
    extra.damage(e.damage() * getConfig().cleaveShare, use.player());
    cue(extra.location().add(0, 1, 0), new FxCue(TamingDeclarations.CUE_PACK_CLEAVE,
            FxArgs.builder().vector("direction",
                extra.location().position().subtract(use.player().location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> fallback.burst(Particles.SWEEP_ATTACK, 1, 0.1D));
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef nextVictim(PlayerRef player, LivingRef struck) {
    double reach = getConfig().cleaveReach;
    LivingRef nearest = null;
    double nearestSquared = reach * reach;
    for (EntityRef entity : struck.nearbyEntities(reach, reach, reach)) {
      if (!(entity instanceof LivingRef living) || entity == struck || entity instanceof PlayerRef || living.isDead()
          || !entity.has(EntityTrait.ENEMY) || PetEvents.ownedBy(entity, player) || !canPVE(player, living)) {
        continue;
      }
      double distanceSquared = living.location().distanceSquared(struck.location());
      if (distanceSquared <= nearestSquared) {
        nearestSquared = distanceSquared;
        nearest = living;
      }
    }
    return nearest;
  }

  @ConfigDescription("A pet's kill makes your next axe hit cleave one more creature.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after a pet's kill the extra cleave waits for your axe hit, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give more time to land the hit.")
    long[] windowMillisByLevel = {4_000L, 6_000L, 8_000L};
    @ConfigDoc(value = "Share of your axe hit dealt to the extra creature.", impact = "Higher values make the extra cleave hit harder.")
    double cleaveShare = 0.5D;
    @ConfigDoc(value = "Farthest the extra creature stands from the one you hit, in blocks.", impact = "Higher values find an extra creature more often.")
    double cleaveReach = 3D;
  }
}
