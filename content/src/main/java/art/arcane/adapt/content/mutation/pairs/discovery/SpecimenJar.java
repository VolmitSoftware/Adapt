package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.discovery.SpeciesNotes;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Discovery leading Brewing, third ability: your first kill of a species for Field Notes can drop a brewing
 * ingredient taken from it.
 */
public final class SpecimenJar extends PairAbility<SpecimenJar.Config> {
  private static final Map<String, String> INGREDIENTS = Map.ofEntries(Map.entry("spider", "spider_eye"),
      Map.entry("cave_spider", "fermented_spider_eye"), Map.entry("slime", "slime_ball"), Map.entry("magma_cube", "magma_cream"),
      Map.entry("blaze", "blaze_powder"), Map.entry("phantom", "phantom_membrane"), Map.entry("ghast", "ghast_tear"),
      Map.entry("rabbit", "rabbit_foot"), Map.entry("pufferfish", "pufferfish"), Map.entry("turtle", "turtle_scute"),
      Map.entry("breeze", "breeze_rod"), Map.entry("witch", "glowstone_dust"), Map.entry("zombie", "rotten_flesh"));

  public SpecimenJar(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(DiscoveryFieldNotes.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(chance(level), 0), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.NORMAL, ignoreCancelled = true)
  public void on(EntityDeathEvent e) {
    LivingRef victim = e.entity();
    PlayerRef killer = SpeciesNotes.notedKiller(victim);
    String ingredient = INGREDIENTS.get(victim.type().path());
    if (e.platformCancelled() || killer == null || ingredient == null || getActiveLevel(killer) <= 0
        || !PairFinds.notesActive(killer)) {
      return;
    }
    PlayerProfile data = getPlayer(killer);
    if (data != null && SpeciesNotes.bankedBonus(data, victim.type(), Double.MAX_VALUE) <= 0D) {
      fire(killer, victim, victim.location(), Mutations.farmed(killer, victim), ingredient);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    String ingredient = context(String.class);
    if (ingredient == null || ThreadLocalRandom.current().nextDouble() >= chance(use.level())) {
      return Outcome.MISSED;
    }
    use.player().world().dropItemNaturally(use.center().position(), PairFinds.item(ingredient, 1));
    cue(use.center(), FxCue.of(DiscoveryDeclarations.CUE_JAR_GLINT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, use.player(),
        (FxEmitter ignored) -> {
        });
    return Outcome.INSTANT;
  }

  double chance(int level) {
    return Math.max(0D, Math.min(1D, byLevel(getConfig().chanceByLevel, level)));
  }

  @ConfigDescription("Your first kill of a species can drop a brewing ingredient taken from it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Chance of the ingredient at levels 1, 2 and 3.", impact = "Higher values drop ingredients more often.")
    double[] chanceByLevel = {0.3D, 0.5D, 0.7D};
  }
}
