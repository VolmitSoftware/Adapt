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
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Hunter leading Seaborne, third ability: clean kills in water roll sea trophies: prismarine or ink, and rarely a
 * nautilus shell or a drowned's trident.
 */
public final class SeaTrophies extends PairAbility<SeaTrophies.Config> {
  public SeaTrophies(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("nautilus_shell"));
    requires(StalkersTrail.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().rareChanceByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    if (killer != null && victim.isInWater() && getActiveLevel(killer) > 0 && HunterKit.cleanKill(e, killer)) {
      fire(killer, victim, null, Mutations.farmed(killer, victim), e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    boolean dropped = false;
    if (random.nextDouble() < getConfig().commonChance) {
      e.drops().add(AdaptApi.platform().host().items().create(Id.minecraft(random.nextBoolean() ? "prismarine_shard" : "ink_sac")));
      dropped = true;
    }
    if (random.nextDouble() < byLevel(getConfig().rareChanceByLevel, use.level())) {
      boolean drowned = "drowned".equals(e.entity().type().path());
      e.drops().add(AdaptApi.platform().host().items().create(Id.minecraft(drowned ? "trident" : "nautilus_shell")));
      dropped = true;
    }
    if (!dropped) {
      return Outcome.MISSED;
    }
    cue(e.entity().location().add(0D, e.entity().height() * 0.5D, 0D), FxCue.of(HunterPairCues.SEA_TROPHIES), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("Clean kills in water roll sea trophies, rarely a nautilus shell or a drowned's trident.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the rare trophy at levels 1, 2 and 3.", impact = "Higher values find shells and tridents more often.")
    double[] rareChanceByLevel = {0.03D, 0.05D, 0.08D};
    @ConfigDoc(value = "Chance of prismarine or an ink sac.", impact = "Higher values drop common sea trophies more often.")
    double commonChance = 0.5D;
  }
}
