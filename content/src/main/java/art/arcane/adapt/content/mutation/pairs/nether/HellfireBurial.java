package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.tragoul.TragoulBlood;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

/** Nether leading TragOul, third ability: mobs that die in lava or fire near you fill your blood reservoir. */
public final class HellfireBurial extends PairAbility<HellfireBurial.Config> {
  public HellfireBurial(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heartsByLevel, level), 1), 1);
    statLore(v, Format.f(getConfig().reach, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    DamageCause cause = e.cause();
    if (e.platformCancelled() || victim instanceof PlayerRef
        || (cause != DamageCause.LAVA && cause != DamageCause.FIRE && cause != DamageCause.FIRE_TICK)) {
      return;
    }
    PlayerRef player = nearest(victim.location());
    if (player != null) {
      fire(player, victim, victim.location(), Mutations.farmed(player, victim));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    double blood = byLevel(getConfig().heartsByLevel, use.level()) * 2D;
    double stored = TragoulBlood.fill(AdaptApi.content().skill(Id.adapt("tragoul")).orElse(null), use.player(), blood);
    if (stored <= 0D) {
      return Outcome.MISSED;
    }
    Loc at = use.at();
    if (at != null) {
      cue(at.add(0D, 0.6D, 0D),
          new FxCue(NetherDeclarations.Cues.SOUL_TO_GAUGE,
          FxArgs.builder().entity("target", use.player().uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC,
          use.player(), (FxEmitter fallback) -> fallback.burst(Particles.SOUL, 8, 0.4D));
    }
    return Outcome.INSTANT;
  }

  private @Nullable PlayerRef nearest(Loc at) {
    double reach = getConfig().reach;
    PlayerRef best = null;
    double bestDistance = reach * reach;
    for (EntityRef nearby : at.world().nearbyEntities(at.position(), reach, reach, reach)) {
      if (nearby instanceof PlayerRef player && getActiveLevel(player) > 0) {
        double distance = player.location().distanceSquared(at);
        if (distance <= bestDistance) {
          best = player;
          bestDistance = distance;
        }
      }
    }
    return best;
  }

  @ConfigDescription("Mobs that burn to death near you fill your blood reservoir.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hearts of blood each burned mob stores, at levels 1, 2 and 3.", impact = "Higher values fill the reservoir faster.")
    double[] heartsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "How near the mob must die, in blocks.", impact = "Higher values catch deaths further away.")
    double reach = 8D;
  }
}
