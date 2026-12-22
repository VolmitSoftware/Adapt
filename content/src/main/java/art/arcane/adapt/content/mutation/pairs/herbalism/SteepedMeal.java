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
import art.arcane.adapt.content.adaptation.herbalism.HerbalismEffectMarks;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Brewing, first ability: every food point a Herbalist's Hippo meal restores adds time to each
 * beneficial potion effect on the player, until that effect has gained its own starting length in total. The four
 * defensive effects, effects another ability granted and endless effects are never extended.
 */
public final class SteepedMeal extends PairAbility<SteepedMeal.Config> {
  private static final Rgb STEEP = new Rgb(150, 90, 200);
  private final Map<UUID, Map<Id, Track>> tracks = new ConcurrentHashMap<>();
  private final Set<UUID> writing = ConcurrentHashMap.newKeySet();

  public SteepedMeal(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("potion"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().secondsPerFoodByLevel, level) * 1000L, 0), 1);
  }

  /** The length an effect started with and how much meals have added since, reset whenever a drink applies it again. */
  private static final class Track {
    private final int start;
    private int added;

    private Track(int start) {
      this.start = start;
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || writing.contains(player.uuid())) {
      return;
    }
    EffectInstance effect = e.newEffect();
    if (effect == null || e.action() == EntityPotionEffectEvent.Action.REMOVED
        || e.action() == EntityPotionEffectEvent.Action.CLEARED) {
      Map<Id, Track> own = tracks.get(player.uuid());
      if (own != null) {
        own.remove(e.modifiedType());
      }
      return;
    }
    if (getActiveLevel(player) <= 0) {
      return;
    }
    tracks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .put(e.modifiedType(), new Track(effect.durationTicks()));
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
    }, getConfig().restoreCheckTicks);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    tracks.remove(e.player().uuid());
    writing.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Meal meal = context(Meal.class);
    PlayerRef player = use.player();
    Map<Id, Track> own = tracks.get(player.uuid());
    if (meal == null || own == null || own.isEmpty()) {
      return Outcome.MISSED;
    }
    int perMeal = byLevel(getConfig().secondsPerFoodByLevel, use.level()) * 20 * meal.restored();
    List<EffectInstance> longer = new ArrayList<>();
    List<Track> grown = new ArrayList<>();
    for (EffectInstance effect : player.effects()) {
      Track track = own.get(effect.type());
      if (track == null || effect.isInfinite() || getConfig().excludedEffects.contains(effect.type().toString())
          || HerbalismEffectMarks.marked(player, effect.type())
          || AdaptApi.platform().host().registries().effectCategory(effect.type()) != EffectCategory.BENEFICIAL) {
        continue;
      }
      int room = (int) (track.start * getConfig().maxExtensionShare) - track.added;
      int add = Math.min(perMeal, room);
      if (add <= 0) {
        continue;
      }
      track.added += add;
      grown.add(track);
      longer.add(EffectInstance.of(effect.type(), effect.durationTicks() + add, effect.amplifier())
          .withAmbient(effect.ambient()).withParticles(effect.particles()).withIcon(effect.icon()));
    }
    if (longer.isEmpty()) {
      return Outcome.MISSED;
    }
    ScreenPort screen = ScreenPort.current();
    boolean rings = screen.renders(player);
    writing.add(player.uuid());
    try {
      for (int i = 0; i < longer.size(); i++) {
        EffectInstance effect = longer.get(i);
        Track track = grown.get(i);
        player.addEffect(effect);
        if (rings && track.start > 0) {
          rings = screen.hud(player, HudWidgets.EFFECT_RING, FxArgs.builder()
              .id(HudWidgets.EFFECT, effect.type())
              .text(HudWidgets.KEY, effect.type().path())
              .number(HudWidgets.VALUE, Math.min(1D, effect.durationTicks() / (double) (track.start + track.added)))
              .flag(HudWidgets.PULSE, true)
              .color(HudWidgets.COLOR, STEEP)
              .integer(HudWidgets.TICKS, getConfig().ringTicks)
              .build());
        }
      }
    } finally {
      writing.remove(player.uuid());
    }
    if (!rings) {
      HerbalismHungryShield.hudFlash(player, STEEP);
    }
    HerbalismFidelity.cue(this, player.location().add(0D, 1D, 0D), "steep_swirl",
        FxArgs.builder().id("effect", longer.get(longer.size() - 1).type()).build(), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.WHITE_ASH, 1, 0.28D, 0.32D, 0.29D, 0D, 0.01D)
            .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.14F, 1.4F));
    return Outcome.INSTANT;
  }

  private record Meal(int restored) {
  }

  @ConfigDescription("Meals through Herbalist's Hippo add time to your beneficial potions, up to their starting length.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Seconds added to every beneficial potion effect per food point a meal restores, at levels 1, 2 and 3.", impact = "Higher values stretch potions further per meal.")
    int[] secondsPerFoodByLevel = {10, 15, 20};
    @ConfigDoc(value = "Most time meals may add to one effect, as a share of the length it started with.", impact = "1 lets a potion last twice as long; lower values cap it sooner.")
    double maxExtensionShare = 1D;
    @ConfigDoc(value = "Effects meals never extend, as namespaced ids.", impact = "Remove an id to let meals extend that effect.")
    List<String> excludedEffects = new ArrayList<>(List.of("minecraft:resistance", "minecraft:regeneration",
        "minecraft:absorption", "minecraft:health_boost"));
    @ConfigDoc(value = "Ticks after the first bite before the restored food is counted.", impact = "Raise it only if food restores late on your server.")
    long restoreCheckTicks = 2L;
    @ConfigDoc(value = "Ticks the potion ring pulses on the screen after a meal.", impact = "Higher values keep the ring on screen longer.")
    int ringTicks = 40;
  }
}
