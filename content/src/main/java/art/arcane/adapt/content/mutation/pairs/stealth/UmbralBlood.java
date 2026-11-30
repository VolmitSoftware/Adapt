package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/** Stealth leading Trag'oul, second ability: a crouched kill puts blood into your Crimson Tide reservoir. */
public final class UmbralBlood extends PairAbility<UmbralBlood.Config> {
  private static final Id TRAGOUL = Id.adapt("tragoul");

  public UmbralBlood(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().heartsByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = StealthKit.crouchedKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, killer.location(), Mutations.farmed(killer, e.entity()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Skill<?> tragoul = AdaptApi.content().skill(TRAGOUL).filter(Skill::isEnabled).orElse(null);
    PlayerRef player = use.player();
    if (tragoul == null
        || TragoulBlood.fill(tragoul, player, byLevel(getConfig().heartsByLevel, use.level()) * 2D) <= 0D) {
      return Outcome.MISSED;
    }
    fx(player.location().add(0, 1, 0), FxPriority.TRAIL, FxKind.AESTHETIC, player)
        .burst(Particles.DAMAGE_INDICATOR, 4, 0.3D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A crouched kill puts blood into your Crimson Tide reservoir.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Hearts of blood stored per crouched kill at levels 1, 2 and 3.", impact = "Higher values fill the reservoir faster.")
    double[] heartsByLevel = {1D, 1.5D, 2D};
  }
}
