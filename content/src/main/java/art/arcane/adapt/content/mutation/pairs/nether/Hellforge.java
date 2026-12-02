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
import org.jetbrains.annotations.Nullable;

/**
 * Nether leading Golemancy, first ability: catch fire and your golems near you burn with you, unharmed: fire and lava
 * cannot hurt them, and their hits ignite and deal your Magma Skin bonus.
 */
public final class Hellforge extends PairAbility<Hellforge.Config> {
  public Hellforge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.entity() instanceof PlayerRef || !NetherBlazeLeech.isFireDamage(e)) {
      return;
    }
    PlayerRef owner = burningOwner(e.entity());
    if (owner != null) {
      fire(owner, null, e.entity().location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof LivingRef target)) {
      return;
    }
    PlayerRef owner = burningOwner(e.damager());
    if (owner != null && !target.uuid().equals(owner.uuid()) && canDamageTarget(owner, target)) {
      fire(owner, target, target.location(), false, e);
    }
  }

  private static final int BOND_TICKS = 60;

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (hit != null) {
      LivingRef target = use.target();
      if (target == null) {
        return Outcome.MISSED;
      }
      hit.setDamage(hit.damage() + NetherKit.magmaBonus(use.player()));
      NetherKit.layer(hit.damager(), NetherDeclarations.Layers.HELLFORGE, 1, BOND_TICKS);
      NetherMagmaRetort.burn(target, NetherKit.magmaFireTicks(use.player()));
      cue(target.location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.FORGE_STRIKE, FxArgs.builder()
              .vector("from", hit.damager().location().add(0D, 0.8D, 0D).position()).build()), FxPriority.COMBAT,
          FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 6, 0.35D));
      return Outcome.INSTANT;
    }
    EntityDamageEvent burn = context(EntityDamageEvent.class);
    if (burn == null) {
      return Outcome.MISSED;
    }
    burn.setCancelled(true);
    NetherKit.layer(burn.entity(), NetherDeclarations.Layers.HELLFORGE, 0, BOND_TICKS);
    return Outcome.INSTANT;
  }

  private @Nullable PlayerRef burningOwner(EntityRef golem) {
    PlayerRef owner = NetherKit.golemOwner(golem);
    if (owner == null || !NetherKit.burning(owner)) {
      return null;
    }
    int level = getActiveLevel(owner);
    return level > 0 && NetherKit.within(owner, golem, byLevel(getConfig().rangeByLevel, level)) ? owner : null;
  }

  @ConfigDescription("While you burn, your nearby golems ignore fire and their hits ignite with your Magma Skin bonus.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your golems must be, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover golems further away.")
    double[] rangeByLevel = {6D, 9D, 12D};
  }
}
