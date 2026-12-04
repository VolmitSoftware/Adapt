package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Brewing, first ability: clean kills can drop the species' brewing ingredient; at the top level big
 * game drops two.
 */
public final class TrophyReagents extends PairAbility<TrophyReagents.Config> {
  public TrophyReagents(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && getActiveLevel(killer) > 0 && reagent(victim) != null && HunterKit.cleanKill(e, killer)) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    Id reagent = e == null ? null : reagent(e.entity());
    if (reagent == null || ThreadLocalRandom.current().nextDouble() >= byLevel(getConfig().chanceByLevel, use.level())) {
      return Outcome.MISSED;
    }
    int amount = use.level() >= getMaxLevel() && HunterBigGameHunter.isLargeQuarry(e.entity()) ? 2 : 1;
    e.drops().add(AdaptApi.platform().host().items().create(reagent, amount));
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), FxCue.of(HunterPairCues.TROPHY_REAGENTS), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  private @Nullable Id reagent(LivingRef victim) {
    Id type = victim.type();
    String reagent = switch (type.isMinecraft() ? type.path() : "") {
      case "spider", "cave_spider" -> "spider_eye";
      case "blaze" -> "blaze_powder";
      case "ghast" -> "ghast_tear";
      case "rabbit" -> "rabbit_foot";
      case "phantom" -> "phantom_membrane";
      case "magma_cube" -> "magma_cream";
      default -> HunterBigGameHunter.isLargeQuarry(victim) ? getConfig().bigGameReagent : null;
    };
    return reagent == null ? null : Id.parse(reagent.contains(":") ? reagent : "minecraft:" + reagent);
  }

  @ConfigDescription("Clean kills can drop the species' brewing ingredient; at the top level big game drops two.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the ingredient at levels 1, 2 and 3.", impact = "Higher values drop ingredients more often.")
    double[] chanceByLevel = {0.25D, 0.5D, 0.75D};
    @ConfigDoc(value = "Ingredient big game drops, as it has no ingredient of its own.", impact = "Changing it picks what big game gives.")
    String bigGameReagent = "minecraft:ghast_tear";
  }
}
