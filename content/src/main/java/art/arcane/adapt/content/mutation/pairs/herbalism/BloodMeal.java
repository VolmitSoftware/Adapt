package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowables;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismGrowthAura;
import art.arcane.adapt.content.fx.NatureLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

/** Herbalism leading Hunter, third ability: a kill near your fields grows the crops around the body one stage. */
public final class BloodMeal extends PairAbility<BloodMeal.Config> {
  public BloodMeal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(HerbalismGrowthAura.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef body = e.entity();
    if (killer == null || body instanceof PlayerRef || getActiveLevel(killer) <= 0
        || HerbalismParts.level(HerbalismGrowthAura.ID, killer) <= 0) {
      return;
    }
    fire(killer, body, body.location(), Mutations.farmed(killer, body));
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.center();
    PlayerRef player = use.player();
    int radius = (int) Math.round(byLevel(getConfig().radiusByLevel, use.level()));
    BlockRef origin = at.world().blockAt(at);
    int grown = 0;
    for (int dx = -radius; dx <= radius && grown < getConfig().maxCrops; dx++) {
      for (int dz = -radius; dz <= radius && grown < getConfig().maxCrops; dz++) {
        for (int dy = -1; dy <= 1; dy++) {
          BlockRef crop = origin.relative(dx, dy, dz);
          BlockStateRef state = crop.state();
          if (HerbalismGrowables.isCrop(crop.type()) && state.age() >= 0 && state.age() < state.maxAge()
              && HerbalismParts.stepUp(this, player, crop, getConfig().stagesPerCrop,
              2L * Math.max(Math.abs(dx), Math.abs(dz)), 3L, null) > 0) {
            grown++;
            break;
          }
        }
      }
    }
    if (grown <= 0) {
      return Outcome.MISSED;
    }
    HerbalismFidelity.cue(this, at.add(0D, 0.1D, 0D), "blood_seep", FxArgs.builder().number("radius", radius).build(),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter emitter) ->
            NatureLooks.creepRig(this, at, 0.3D, radius, 24, Id.minecraft("red_carpet"), FxKind.AESTHETIC, player));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A kill near your fields grows the crops around the body.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach around the body at levels 1, 2 and 3, in blocks.", impact = "Higher values grow more of the field.")
    double[] radiusByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Growth stages each crop gains.", impact = "Higher values ripen fields faster.")
    int stagesPerCrop = 1;
    @ConfigDoc(value = "Most crops one kill grows.", impact = "Lower values bound the work per kill.")
    int maxCrops = 48;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 10_000L, 10_000L};
    }
  }
}
