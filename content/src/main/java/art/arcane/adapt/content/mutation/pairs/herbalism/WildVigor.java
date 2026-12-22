package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Hunter, first ability: Blood Frenzy never applies its Hunger and fires on an empty bar without
 * Poison; each frenzy feeds the player instead, at most once per spacing window.
 */
public final class WildVigor extends PairAbility<WildVigor.Config> {
  static final String CUE = "wild_vigor";
  static final String STAT_FOOD = "herbalism.wild-vigor.food";
  private final Map<UUID, Long> fedAt = playerState();
  private Subscription cost = Subscription.NONE;

  public WildVigor(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_stew"));
    requires(BloodFrenzy.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().foodByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    cost = BloodFrenzy.costOverride(new VigorCost());
  }

  @Override
  public void unregister() {
    cost.cancel();
    super.unregister();
  }

  private boolean holds(PlayerRef player) {
    return usable() && getActiveLevel(player) > 0 && requirementsMet(player);
  }

  /** Waives the Hunger cost and the empty-bar Poison, and feeds the player once the frenzy has granted. */
  private final class VigorCost implements BloodFrenzy.Cost {
    @Override
    public BloodFrenzy.Verdict verdict(PlayerRef player) {
      return holds(player) ? BloodFrenzy.Verdict.REPLACE : BloodFrenzy.Verdict.DEFAULT;
    }

    @Override
    public void fired(PlayerRef player, int level) {
      long now = AdaptApi.clock().millis();
      Long last = fedAt.get(player.uuid());
      if (last != null && now - last < getConfig().spacingMillis) {
        return;
      }
      fire(player, null, player.location(), false, new Fed(now));
    }
  }

  private record Fed(long at) {
  }

  @Override
  public Outcome run(BlockUse use) {
    Fed fed = context(Fed.class);
    if (fed == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int food = byLevel(getConfig().foodByLevel, use.level());
    fedAt.put(player.uuid(), fed.at());
    HerbalismHungryHippo.feed(player, food);
    addStat(player, STAT_FOOD, food);
    HerbalismFidelity.cue(this, player, CUE, FxArgs.builder().integer("food", food).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.dust(SkillMaterial.HERBALISM_LEAF, 0.7F), 4, 0D, 1.1D, 0D, 0.25D, 0D)
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), 4, 0D, 1.1D, 0D, 0.25D, 0D)
            .sound(Sounds.ENTITY_GENERIC_EAT, getConfig().eatVolume, 1.1F));
    return Outcome.QUIET;
  }

  @ConfigDescription("Blood Frenzy no longer gives Hunger or empty-bar Poison; each frenzy feeds you instead.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Food points each frenzy restores at levels 1, 2 and 3.", impact = "Higher values refill the bar faster in a fight.")
    int[] foodByLevel = {1, 2, 3};
    @ConfigDoc(value = "Shortest gap between two frenzy meals, in milliseconds.", impact = "Lower values feed more often in a long fight.")
    long spacingMillis = 1_000L;
    @ConfigDoc(value = "Volume of the eating sound on each meal.", impact = "Higher values make each meal louder.")
    float eatVolume = 0.35F;
  }
}
