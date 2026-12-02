package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.nether.NetherMagmaRetort;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Nether leading Taming, first ability: while you are in the Nether or on fire, your pets near you take no fire, lava
 * or magma damage, and their bites can set targets alight as Magma Skin does.
 */
public final class HoundsOfHell extends PairAbility<HoundsOfHell.Config> {
  public HoundsOfHell(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_mutton"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().igniteChanceByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.entity() instanceof PlayerRef || !NetherBlazeLeech.isFireDamage(e)) {
      return;
    }
    PlayerRef owner = guarding(e.entity());
    if (owner != null) {
      fire(owner, e.entity() instanceof LivingRef pet ? pet : null, e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!NetherMagmaRetort.isMelee(e.cause()) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    PlayerRef owner = guarding(e.damager());
    if (owner != null && !target.uuid().equals(owner.uuid()) && canDamageTarget(owner, target)) {
      fire(owner, target, target.location(), false, e);
    }
  }

  private static final int BOND_TICKS = 60;

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent bite = context(EntityDamageByEntityEvent.class);
    if (bite != null) {
      LivingRef target = use.target();
      if (target == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().igniteChanceByLevel, use.level())) {
        return Outcome.MISSED;
      }
      NetherMagmaRetort.burn(target, NetherKit.magmaFireTicks(use.player()));
      NetherKit.layer(bite.damager(), NetherDeclarations.Layers.HELLHOUND, 1, BOND_TICKS);
      cue(target.location().add(0D, 0.6D, 0D), new FxCue(NetherDeclarations.Cues.HOUND_BITE, FxArgs.builder()
              .vector("from", bite.damager().location().add(0D, 0.6D, 0D).position()).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 5, 0.3D));
      return Outcome.INSTANT;
    }
    EntityDamageEvent burn = context(EntityDamageEvent.class);
    if (burn == null) {
      return Outcome.MISSED;
    }
    burn.setCancelled(true);
    burn.entity().setFireTicks(0);
    NetherKit.layer(burn.entity(), NetherDeclarations.Layers.HELLHOUND, 0, BOND_TICKS);
    return Outcome.INSTANT;
  }

  private PlayerRef guarding(EntityRef pet) {
    PlayerRef owner = NetherKit.petOwner(pet);
    if (owner == null || (!NetherKit.inNether(owner) && !NetherKit.burning(owner))) {
      return null;
    }
    int level = getActiveLevel(owner);
    return level > 0 && NetherKit.within(owner, pet, byLevel(getConfig().rangeByLevel, level)) ? owner : null;
  }

  @ConfigDescription("In the Nether or on fire, your nearby pets ignore fire and their bites ignite.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your pets must be, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover pets further away.")
    double[] rangeByLevel = {6D, 9D, 12D};
    @ConfigDoc(value = "Chance a pet's bite sets the target alight, at levels 1, 2 and 3.", impact = "Higher values ignite more often.")
    double[] igniteChanceByLevel = {0.3D, 0.6D, 1D};
  }
}
