package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.brewing.upgraded.MasterDistiller;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import java.util.List;

/**
 * Discovery leading Brewing, first ability: the first visit to a biome brews a potion suited to it into an empty bottle
 * you carry: Fire Resistance in the Nether and deserts, Water Breathing at sea, Night Vision in caves, Swiftness on
 * open grassland, Regeneration elsewhere.
 */
public final class LocalRemedy extends PairAbility<LocalRemedy.Config> {
  private static final Id BOTTLE = Id.minecraft("glass_bottle");

  private final FirstSight firsts = new FirstSight("local-remedy");

  public LocalRemedy(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
    setInterval(500);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(minutes(level) * 60_000D, 0), 1);
    statLore(v, "+" + Format.pc(lingeringBonus(level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (getActiveLevel(player) <= 0) {
            return;
          }
          FirstSight.Visit visit = firsts.check(data, player);
          if (visit != null && visit.kind() == FirstSight.Kind.BIOME) {
            fire(player, null, player.location(), false, visit);
          }
        });
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    FirstSight.Visit visit = context(FirstSight.Visit.class);
    PlayerRef player = use.player();
    if (visit == null || !player.inventory().contains(BOTTLE, 1)) {
      return Outcome.MISSED;
    }
    Id effect = Id.minecraft(remedy(visit.type().path(), player.location().blockY()));
    MasterDistiller distiller = PairAbility.owned(MasterDistiller.ID, MasterDistiller.class);
    double bonus = distiller != null && distiller.getActiveLevel(player) > 0 ? lingeringBonus(use.level()) : 0D;
    int ticks = (int) Math.round(minutes(use.level()) * 1200D * (1D + bonus));
    ItemRef potion = PairFinds.item("potion", 1);
    potion.setPotionContents(PotionContents.EMPTY.withCustomEffects(List.of(EffectInstance.of(effect, ticks, 0)))
        .withName(text("potion").withMarkup("effect", Format.capitalizeWords(effect.path().replace('_', ' '))).resolve()));
    player.inventory().removeItem(BOTTLE, 1);
    PairFinds.give(player, potion);
    cue(player, new FxCue(DiscoveryDeclarations.CUE_REMEDY, FxArgs.builder()
        .vector("direction", player.location().direction()).id("effect", effect).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, fx -> fx
            .particle(Particles.SPLASH, 2, 0, 0.95, 0, 0.08, 0)
            .sound(Id.minecraft("item.bottle.fill"), 0.5F, 1.2F));
    return Outcome.INSTANT;
  }

  /** The effect suited to a biome, by its name, and to the depth the player stands at. */
  static String remedy(String biome, int y) {
    if (biome.contains("nether") || biome.contains("basalt") || biome.contains("crimson") || biome.contains("warped")
        || biome.contains("soul_sand") || biome.contains("desert") || biome.contains("badlands")) {
      return "fire_resistance";
    }
    if (biome.contains("ocean") || biome.contains("river") || biome.contains("beach")) {
      return "water_breathing";
    }
    if (biome.contains("cave") || biome.contains("deep_dark") || y < 40) {
      return "night_vision";
    }
    if (biome.contains("plains") || biome.contains("savanna") || biome.contains("meadow")) {
      return "speed";
    }
    return "regeneration";
  }

  double minutes(int level) {
    return Math.max(0.1D, byLevel(getConfig().minutesByLevel, level));
  }

  double lingeringBonus(int level) {
    return Math.max(0D, byLevel(getConfig().lingeringBonusByLevel, level));
  }

  @ConfigDescription("The first visit to a biome brews a potion suited to it into an empty bottle you carry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Potion length at levels 1, 2 and 3, in minutes.", impact = "Higher values brew longer potions.")
    double[] minutesByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "Extra length with Master Distiller, which stands in for Lingering Brew, at levels 1, 2 and 3.", impact = "Higher values brew longer potions for distillers.")
    double[] lingeringBonusByLevel = {0D, 0.5D, 1D};
  }
}
