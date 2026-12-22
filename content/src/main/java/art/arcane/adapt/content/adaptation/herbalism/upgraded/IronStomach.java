package art.arcane.adapt.content.adaptation.herbalism.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Hungry Shield and Herbalist's Hippo fused: every damage type is paid from hunger first, and each meal adds its own
 * food value again once it has been eaten.
 */
public class IronStomach extends SkillUpgrade<IronStomach.Config> {
  public static final Id ID = Id.adapt("herbalism/upgrade/iron_stomach");

  private final HerbalismHungerShield shield = new HerbalismHungerShield(this, cooldowns(), cooldowns(), cooldowns(),
      (PlayerRef p, double absorbed) -> {
        addStat(p, "herbalism.iron-stomach.damage-absorbed", (int) Math.ceil(absorbed));
      });

  public IronStomach() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("golden_carrot"));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, Format.pc(getEffectiveness(level), 0), 1);
    statLore(v, Format.pc(getConfig().extraMealShare, 0), 2);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p)) {
      return;
    }

    withAdaptedPlayer(p, e, () -> {
      int level = getActiveLevel(p);
      if (level > 0) {
        double share = HerbalismHungerShield.shareFor(p, e, getEffectiveness(level), getConfig().maxEffectiveness);
        shield.absorb(p, e, share, false, getConfig().dotChargeIntervalMs);
      }
    });
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef p = e.player();
    Id food = e.item().type();
    if (e.isCancelled() || !HerbalismHungryHippo.isFood(food) || !hasActiveAdaptation(p)) {
      return;
    }

    int before = p.foodLevel();
    AdaptApi.scheduler().runEntity(p, () -> secondHelping(p, food, before), 1);
  }

  /**
   * Iron Stomach's absorb on a hit someone else took, such as a pet, paid from {@code payer}'s food down to
   * {@code foodFloor} and sharing the payer's damage over time interval; the damage absorbed.
   */
  public double absorbFor(PlayerRef payer, EntityDamageEvent hit, double share, int foodFloor) {
    return shield.absorbFor(payer, hit, Math.min(share, getConfig().maxEffectiveness), foodFloor,
        getConfig().dotChargeIntervalMs);
  }

  /**
   * Feeds the player one {@code food} as eating it would, plus Iron Stomach's extra meal share while it is active,
   * capped at a full bar.
   */
  public void feed(PlayerRef player, ItemRef food) {
    int nutrition = food == null || food.isEmpty() ? 0 : HerbalismHungryHippo.nutrition(food.type());
    if (nutrition <= 0) {
      return;
    }
    int extra = getActiveLevel(player) > 0 ? extraFood(nutrition) : 0;
    HerbalismHungryHippo.feed(player, nutrition + extra);
    if (extra > 0) {
      addStat(player, "herbalism.iron-stomach.bonus-food", extra);
    }
  }

  private int extraFood(int gained) {
    return (int) Math.round(gained * getConfig().extraMealShare);
  }

  private void secondHelping(PlayerRef p, Id food, int before) {
    int level = getActiveLevel(p);
    int extra = extraFood(p.foodLevel() - before);
    if (level <= 0 || extra <= 0) {
      return;
    }

    HerbalismHungryHippo.feed(p, extra);
    addStat(p, "herbalism.iron-stomach.bonus-food", extra);
    HerbalismHungryHippo.mealFx(this, p, food, level);
    HerbalismFidelity.cue(this, (EntityRef) p, "second_helping", FxArgs.builder().id("food", food).build(),
        FxPriority.AMBIENT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(
            Particles.itemCrack(AdaptApi.platform().host().items().create(food, 1)), 3, 0D, 1.3D, 0D, 0.15D, 0.05D));
  }

  public double getEffectiveness(int level) {
    return Math.min(getConfig().maxEffectiveness, getConfig().effectivenessBase + (level * getConfig().effectivenessPerLevel));
  }

  @ConfigDescription("Hunger takes 50 to 80% of every damage type before your health, and food fills twice as much.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Share of each hit paid from hunger before level scaling.", impact = "Higher values move more damage onto your food bar.")
    double effectivenessBase = 0.35;
    @ConfigDoc(value = "Share of each hit paid from hunger added per level.", impact = "Higher values reward higher levels more.")
    double effectivenessPerLevel = 0.15;
    @ConfigDoc(value = "Highest share of a hit paid from hunger at any level.", impact = "Caps the absorption.")
    double maxEffectiveness = 0.9;
    @ConfigDoc(value = "Milliseconds between hunger charges for damage over time such as fire, poison and drowning.", impact = "Higher values let more ticks through but drain food slower.")
    long dotChargeIntervalMs = 1000;
    @ConfigDoc(value = "Food a meal adds again, as a share of what it gave.", impact = "1 doubles every meal; higher values fill even more.")
    double extraMealShare = 1.0;
  }
}
