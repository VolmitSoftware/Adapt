package art.arcane.adapt.content.mutation.pairs.blocking;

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
import art.arcane.adapt.content.adaptation.axe.AxeCleaveArc;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/** Blocking leading Axes, second ability: a Bulwark Bash with an axe carries through Cleave's cone. */
public final class SplittingBash extends ShieldAbility<SplittingBash.Config> {
  private final AxeCleaveArc arc = new AxeCleaveArc(this, () -> true);

  public SplittingBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("diamond_axe"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  public void unregister() {
    arc.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().extraTargetsByLevel, level), 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, EntityDamageByEntityEvent hit) {
    if (ItemKinds.isAxe(striker.inventory().mainHand())) {
      fire(striker, target, null, false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef primary = use.target();
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    if (primary == null || hit == null) {
      return Outcome.MISSED;
    }
    PlayerRef p = use.player();
    List<LivingRef> others = arc.targets(p, primary, getConfig().radius, getConfig().halfArcDegrees,
        byLevel(getConfig().extraTargetsByLevel, use.level()), false, true);
    if (others.isEmpty()) {
      return Outcome.MISSED;
    }
    double damage = hit.damage() * byLevel(getConfig().shareByLevel, use.level());
    long now = System.currentTimeMillis();
    GuardFx.shock(primary.location(), getConfig().radius, 0.6D, p);
    for (LivingRef other : others) {
      arc.strike(other, p, damage, now, (LivingRef struck) -> cue(struck.location().add(0, 1D, 0),
          new FxCue(BlockingDeclarations.CUE_CLEAVE_ARC, FxArgs.builder()
              .vector("direction", struck.location().position().subtract(p.location().position())).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, p,
          (FxEmitter fallback) -> fallback.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D)));
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Bulwark Bash with an axe also strikes the creatures beside the target, in Cleave's cone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the bash dealt to each other creature at levels 1, 2 and 3.", impact = "Higher values hit the crowd harder.")
    double[] shareByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Most other creatures struck at levels 1, 2 and 3.", impact = "Higher values reach more of the crowd.")
    int[] extraTargetsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Blocks around the target the cone reaches.", impact = "Higher values reach farther.")
    double radius = 3D;
    @ConfigDoc(value = "Half the cone's width in degrees, from your look.", impact = "Higher values make the cone wider.")
    double halfArcDegrees = 60D;
  }
}
