package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.nether.NetherBlastWard;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Nether leading Taming, third ability: Ghast Ward spreads over your pets near you, so ghast fireballs and other
 * explosions hurt them less too.
 */
public final class BlastCover extends PairAbility<BlastCover.Config> {
  public BlastCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ghast_tear"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().wardShareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.entity() instanceof PlayerRef || e.damage() <= 0D) {
      return;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    if (!fireball && !NetherBlastWard.isExplosion(e.cause())) {
      return;
    }
    PlayerRef owner = NetherKit.petOwner(e.entity());
    if (owner == null) {
      return;
    }
    int level = getActiveLevel(owner);
    if (level > 0 && NetherKit.within(owner, e.entity(), byLevel(getConfig().rangeByLevel, level))) {
      fire(owner, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    boolean fireball = e instanceof EntityDamageByEntityEvent byEntity && NetherKit.ghastFireball(byEntity.damager());
    double ward = fireball ? NetherKit.wardFireball(use.player()) : NetherKit.wardExplosion(use.player());
    double cut = ward * byLevel(getConfig().wardShareByLevel, use.level());
    if (cut <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - cut));
    cue(e.entity().location().add(0D, 0.8D, 0D), new FxCue(NetherDeclarations.Cues.SOUL_SHELL, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter fallback) -> Looks.shellRig(this, e.entity().location().add(0D, 0.8D, 0D), 0.9D, true, 10,
            new Rgb(70, 210, 220), FxKind.AESTHETIC, use.player()));

    return Outcome.INSTANT;
  }

  @ConfigDescription("Ghast Ward also softens explosions for your nearby pets.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How near your pets must be, in blocks, at levels 1, 2 and 3.", impact = "Higher values cover pets further away.")
    double[] rangeByLevel = {12D, 16D, 20D};
    @ConfigDoc(value = "Share of your Ghast Ward cut your pets get, at levels 1, 2 and 3.", impact = "Higher values protect pets more.")
    double[] wardShareByLevel = {0.5D, 0.75D, 1D};
  }
}
