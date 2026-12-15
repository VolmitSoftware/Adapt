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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Brewing, first ability: a meal through Herbalist's Hippo adds time to each beneficial potion
 * effect for every food point it restored, never past the length the effect started with.
 */
public final class SteepedMeal extends PairAbility<SteepedMeal.Config> {
  private static final Rgb STEEP = new Rgb(150, 90, 200);
  private final Map<UUID, Map<Id, Integer>> startTicks = new ConcurrentHashMap<>();

  public SteepedMeal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().millisPerFoodByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    EffectInstance effect = e.newEffect();
    if (effect == null || e.action() == EntityPotionEffectEvent.Action.REMOVED
        || e.action() == EntityPotionEffectEvent.Action.CLEARED) {
      Map<Id, Integer> starts = startTicks.get(player.uuid());
      if (starts != null) {
        starts.remove(e.modifiedType());
      }
      return;
    }
    Map<Id, Integer> starts = startTicks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (e.action() == EntityPotionEffectEvent.Action.ADDED) {
      starts.put(e.modifiedType(), effect.durationTicks());
    } else {
      starts.merge(e.modifiedType(), effect.durationTicks(), Math::max);
    }
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(e.item().type())
        || HerbalismParts.level(HerbalismHungryHippo.ID, player) <= 0) {
      return;
    }
    int before = player.foodLevel();
    AdaptApi.scheduler().runEntity(player, () -> {
      int restored = player.foodLevel() - before;
      if (restored > 0) {
        fire(player, null, player.location(), false, new Meal(restored));
      }
    }, 2L);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    startTicks.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Meal meal = context(Meal.class);
    PlayerRef player = use.player();
    Map<Id, Integer> starts = startTicks.get(player.uuid());
    if (meal == null || starts == null || starts.isEmpty()) {
      return Outcome.MISSED;
    }
    int added = (int) (byLevel(getConfig().millisPerFoodByLevel, use.level()) / 50L) * meal.restored();
    List<EffectInstance> longer = new ArrayList<>();
    for (EffectInstance effect : player.effects()) {
      Integer start = starts.get(effect.type());
      if (start == null || effect.isInfinite() || effect.durationTicks() >= start
          || AdaptApi.platform().host().registries().effectCategory(effect.type()) != EffectCategory.BENEFICIAL) {
        continue;
      }
      longer.add(EffectInstance.of(effect.type(), Math.min(start, effect.durationTicks() + added), effect.amplifier())
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
    }
    if (longer.isEmpty()) {
      return Outcome.MISSED;
    }
    ScreenPort screen = ScreenPort.current();
    boolean rings = screen.renders(player);
    for (EffectInstance effect : longer) {
      player.addEffect(effect);
      Integer start = starts.get(effect.type());
      if (rings && start != null && start > 0) {
        rings = screen.hud(player, HudWidgets.EFFECT_RING, FxArgs.builder()
            .id(HudWidgets.EFFECT, effect.type())
            .text(HudWidgets.KEY, effect.type().path())
            .number(HudWidgets.VALUE, Math.min(1D, effect.durationTicks() / (double) start))
            .flag(HudWidgets.PULSE, true)
            .color(HudWidgets.COLOR, STEEP)
            .integer(HudWidgets.TICKS, 40)
            .build());
      }
    }
    if (!rings) {
      HerbalismHungryShield.hudFlash(player, STEEP);
    }
    HerbalismFidelity.cue(this, player.location().add(0D, 1D, 0D), "steep_swirl", FxArgs.EMPTY, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.WHITE_ASH, 1, 0.28D, 0.32D, 0.29D, 0D, 0.01D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.14F, 1.4F));
    return Outcome.INSTANT;
  }

  private record Meal(int restored) {
  }

  @ConfigDescription("Meals through Herbalist's Hippo add time to your beneficial potions, up to their starting length.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Potion time added per food point restored at levels 1, 2 and 3, in milliseconds.", impact = "Higher values stretch potions further per meal.")
    long[] millisPerFoodByLevel = {4_000L, 6_000L, 8_000L};
  }
}
