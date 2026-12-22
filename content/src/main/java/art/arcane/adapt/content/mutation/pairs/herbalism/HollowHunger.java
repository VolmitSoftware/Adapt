package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayList;
import java.util.List;

/**
 * Herbalism leading Hunter, third ability: Blood Frenzy reads the missing share of the food bar, capped where Iron
 * Stomach stops spending, as a wound alongside missing health and takes the larger.
 */
public final class HollowHunger extends PairAbility<HollowHunger.Config> {
  static final String CUE = "hollow_hunger";
  static final String STAT_DRIVEN = "herbalism.hollow-hunger.frenzies";
  private static final double FULL_BAR = 20D;
  private final List<Subscription> hooks = new ArrayList<>();

  public HollowHunger(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bowl"));
    requires(BloodFrenzy.ID, IronStomach.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().factorByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    hooks.add(BloodFrenzy.missingShare(this::missing));
    hooks.add(BloodFrenzy.onFrenzy((BloodFrenzy.Grant grant) -> {
      PlayerRef player = grant.player();
      if (missing(player) > 1D - player.health() / player.maxHealth()) {
        fire(player, null, player.location(), false, grant);
      }
    }));
  }

  @Override
  public void unregister() {
    for (Subscription hook : hooks) {
      hook.cancel();
    }
    hooks.clear();
    super.unregister();
  }

  /** The food wound: the missing share of the bar up to the cap, times the level's factor; 0 without the ability. */
  double missing(PlayerRef player) {
    int level = getActiveLevel(player);
    if (!usable() || level <= 0 || !requirementsMet(player)) {
      return 0D;
    }
    double share = Math.min(getConfig().maxFoodShare, Math.max(0D, (FULL_BAR - player.foodLevel()) / FULL_BAR));
    return share * byLevel(getConfig().factorByLevel, level);
  }

  @Override
  public Outcome run(BlockUse use) {
    BloodFrenzy.Grant grant = context(BloodFrenzy.Grant.class);
    if (grant == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int ticks = Math.max(1, grant.buffTicks());
    addStat(player, STAT_DRIVEN, 1);
    HudStatus.duration(player.uuid(), this, grant.at(), ticks * 50L);
    HerbalismFidelity.cue(this, player, CUE, FxArgs.builder().integer("ticks", ticks)
            .number("share", missing(player)).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter
            .particle(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.6F), 5, 0D, 0.9D, 0D, 0.2D, 0D));
    return Outcome.QUIET;
  }

  @ConfigDescription("Blood Frenzy also grows with your missing food, up to where Iron Stomach stops spending it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the missing food that counts as a wound at levels 1, 2 and 3.", impact = "Higher values let an empty stomach wind the frenzy higher.")
    double[] factorByLevel = {0.8D, 0.9D, 1.0D};
    @ConfigDoc(value = "Most of the food bar that can count as missing, as a share; 0.7 is Iron Stomach's floor of 6.", impact = "Higher values let the food wound grow past Iron Stomach's floor.")
    double maxFoodShare = 0.7D;
  }
}
