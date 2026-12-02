package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.PairAbsorption;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Blocking, first ability: for a few seconds after you eat, blocked hits cost your shield no
 * durability and give back the meal's saturation as absorption.
 */
public final class WellFedGuard extends PairAbility<WellFedGuard.Config> {
  private final Map<UUID, Meal> meals = new ConcurrentHashMap<>();

  public WellFedGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().absorptionByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) > 0 && HerbalismHungryHippo.isFood(e.item().type())) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(PlayerItemDamageEvent e) {
    Meal meal = meals.get(e.player().uuid());
    if (meal != null && meal.until() > System.currentTimeMillis() && BlockingShields.isShield(e.item())) {
      e.setDamage(0);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.blockedDamage() <= 0D) {
      return;
    }
    Meal meal = meals.get(player.uuid());
    if (meal == null || meal.until() <= System.currentTimeMillis()) {
      meals.remove(player.uuid());
      return;
    }
    double give = Math.min(meal.pool(), meal.cap() - player.absorption());
    if (give <= 0D) {
      return;
    }
    PairAbsorption.set(this, player, player.absorption() + give);
    meals.put(player.uuid(), new Meal(meal.until(), meal.pool() - give, meal.cap()));
    Vec3 look = player.location().direction();
    Loc face = player.location().add(look.x() * 0.7D, 1.1D, look.z() * 0.7D);
    HerbalismFidelity.cue(this, face, "sprout_puff", FxArgs.EMPTY, FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 4, 0.4D));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    meals.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long window = byLevel(getConfig().windowMillisByLevel, use.level());
    double cap = byLevel(getConfig().absorptionByLevel, use.level());
    float before = player.saturation();
    meals.put(player.uuid(), new Meal(System.currentTimeMillis() + window, cap, cap));
    AdaptApi.scheduler().runEntity(player, () -> {
      Meal meal = meals.get(player.uuid());
      double gained = Math.max(getConfig().leastAbsorption, player.saturation() - before);
      if (meal != null) {
        meals.put(player.uuid(), new Meal(meal.until(), Math.min(cap, gained), cap));
      }
    }, 1L);
    return Outcome.lasting(player, (int) (window / 50L));
  }

  private record Meal(long until, double pool, double cap) {
  }

  @ConfigDescription("After eating, blocked hits cost your shield no durability and give absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the guard lasts after a meal at levels 1, 2 and 3, in milliseconds.", impact = "Higher values cover more of a fight.")
    long[] windowMillisByLevel = {5_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Most absorption one meal gives at levels 1, 2 and 3.", impact = "Higher values turn more of the meal into protection.")
    double[] absorptionByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Absorption a meal gives at least, even when it added no saturation.", impact = "Higher values reward small snacks more.")
    double leastAbsorption = 1D;
  }
}
