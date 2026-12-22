package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungerShield;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Herbalism, third ability: Blood Frenzy costs food instead of Hunger and the empty-bar Poison, hits
 * Iron Stomach absorbs still set it off, and the first food finished in each frenzy heals a capped amount.
 */
public final class HuntersLarder extends PairAbility<HuntersLarder.Config> {
  private final Map<UUID, Window> windows = playerState();
  private Subscription cost = Subscription.NONE;
  private Subscription frenzy = Subscription.NONE;
  private Subscription absorb = Subscription.NONE;

  public HuntersLarder(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_porkchop"));
    requires(BloodFrenzy.ID, IronStomach.ID);
  }

  /** One frenzy's meal: when it ends and whether its first food has been eaten. */
  private static final class Window {
    private final long until;
    private boolean eaten;

    private Window(long until) {
      this.until = until;
    }
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, getConfig().foodCost, 1);
    statLore(v, Format.f(getConfig().healCap, 0), 2);
    statLore(v, Format.f(getConfig().pvpHealCap, 0), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    cost = BloodFrenzy.costOverride(new LarderCost());
    frenzy = BloodFrenzy.onFrenzy((BloodFrenzy.Grant grant) -> {
      if (holds(grant.player())) {
        windows.put(grant.player().uuid(), new Window(grant.until()));
      }
    });
    absorb = HerbalismHungerShield.onAbsorb(new Absorbed());
  }

  @Override
  public void unregister() {
    cost.cancel();
    frenzy.cancel();
    absorb.cancel();
    super.unregister();
  }

  private boolean holds(PlayerRef player) {
    return usable() && getActiveLevel(player) > 0 && requirementsMet(player);
  }

  /** Charges food in place of Hunger and Poison, and refuses a frenzy the player cannot pay for. */
  private final class LarderCost implements BloodFrenzy.Cost {
    @Override
    public BloodFrenzy.Verdict verdict(PlayerRef player) {
      if (!holds(player)) {
        return BloodFrenzy.Verdict.DEFAULT;
      }
      return player.foodLevel() >= getConfig().foodCost ? BloodFrenzy.Verdict.REPLACE : BloodFrenzy.Verdict.REFUSE;
    }

    @Override
    public void fired(PlayerRef player, int level) {
      player.setFoodLevel(Math.max(0, player.foodLevel() - getConfig().foodCost));
    }
  }

  /** A hit Iron Stomach paid for with food still sets Blood Frenzy off. */
  private final class Absorbed implements HerbalismHungerShield.AbsorbHook {
    @Override
    public void absorbed(PlayerRef player, EntityDamageEvent hit, double absorbed, double incoming) {
      BloodFrenzy blood = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
      if (blood == null || !holds(player) || !blood.isAdaptableDamageCause(hit) || blood.lastGrant(player) != null) {
        return;
      }
      blood.frenzy(player, player.health() / player.maxHealth(), BloodFrenzy.Cause.STRUCK, true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Window window = windows.get(player.uuid());
    int food = HerbalismHungryHippo.nutrition(e.item().type());
    if (e.isCancelled() || window == null || window.eaten || food <= 0 || System.currentTimeMillis() >= window.until
        || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, food);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Integer food = context(Integer.class);
    Window window = windows.get(player.uuid());
    if (food == null || window == null || window.eaten) {
      return Outcome.MISSED;
    }
    window.eaten = true;
    double cap = CombatTag.since(player, CombatTag.Side.TAKEN, true) <= getConfig().pvpWindowMillis
        ? getConfig().pvpHealCap : getConfig().healCap;
    double heal = Math.min(food * getConfig().healPerFood, cap);
    if (heal <= 0D || player.health() >= player.maxHealth()) {
      return Outcome.MISSED;
    }
    player.heal(heal);
    cue(player.location().add(0D, player.height() * 0.6D, 0D), new FxCue(HunterPairCues.HUNTERS_LARDER,
            FxArgs.builder().number("heal", heal).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.HEART, 1, 0D, 0.2D, 0D, 0.2D, 0D)
            .chord(Sounds.ENTITY_GENERIC_EAT, 0.5F, 1F, Sounds.ENTITY_PLAYER_BURP, 0.2F, 1.4F));
    addStat(player, "hunter.hunters-larder.health", heal);
    return Outcome.QUIET;
  }

  @ConfigDescription("Blood Frenzy costs food instead of Hunger or Poison, hits your stomach absorbs still set it off, and the first food you eat in each frenzy heals you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Food points each frenzy costs; no frenzy fires below this.", impact = "Higher values make each frenzy cost more of the bar.")
    int foodCost = 2;
    @ConfigDoc(value = "Health healed per food point the first meal of a frenzy restores.", impact = "Higher values heal more per meal.")
    double healPerFood = 1D;
    @ConfigDoc(value = "Most health the first meal of a frenzy heals.", impact = "Higher values let one meal heal more.")
    double healCap = 6D;
    @ConfigDoc(value = "Most health that meal heals when a player hit you recently.", impact = "Higher values let the meal heal more in a duel.")
    double pvpHealCap = 3D;
    @ConfigDoc(value = "How long after a hit from a player the lower heal cap applies, in milliseconds.", impact = "Higher values keep the lower cap longer after a duel hit.")
    long pvpWindowMillis = 10_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{0L, 0L, 0L};
    }
  }
}
