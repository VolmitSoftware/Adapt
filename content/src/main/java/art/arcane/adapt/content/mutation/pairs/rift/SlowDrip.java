package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.preference.CommonPreferences;
import art.arcane.adapt.api.preference.PlayerPreference;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.platform.RegistryLookup;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Rift leading Brewing, second ability: drinkable beneficial potions in the ender chest drip their effects into the
 * player one bottle at a time, each effect stretched, and the next bottle is drawn as an effect runs low.
 */
public final class SlowDrip extends PairAbility<SlowDrip.Config> {
  private static final Id CUE = Id.adapt("rift/slow_drip");
  private static final Id POTION = Id.minecraft("potion");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final Id BOTTLE_EMPTY = Id.minecraft("item.bottle.empty");
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
  private static final Map<Id, PlayerPreference<CommonPreferences.Toggle>> CONTROLS = controls();

  /** What an effect the drip applied looked like, to tell it from one the player drank. */
  private record Drip(int amplifier, int ticks) {
  }

  private final Map<UUID, Map<Id, Drip>> dripped = new java.util.concurrent.ConcurrentHashMap<>();
  private final Map<UUID, Long> pausedUntil = new java.util.concurrent.ConcurrentHashMap<>();
  private Subscription stretchGuard;

  public SlowDrip(MutationSlot slot) {
    super(slot, Config.class, POTION);
    setInterval(1000);
  }

  @Override
  protected void onRuntimeActivated() {
    stretchGuard = TimeLord.skipStretch((PlayerRef player, Id type) -> {
      Map<Id, Drip> own = dripped.get(player.uuid());
      return own != null && own.containsKey(type);
    });
  }

  @Override
  public void unregister() {
    if (stretchGuard != null) {
      stretchGuard.cancel();
      stretchGuard = null;
    }
    dripped.clear();
    pausedUntil.clear();
    super.unregister();
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public List<PlayerPreference<?>> getPlayerPreferences() {
    List<PlayerPreference<?>> all = new ArrayList<>();
    all.add(CommonPreferences.ENABLED);
    all.addAll(CONTROLS.values());
    return all;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().slotsByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().durationMultiplierByLevel, level), 1) + "x", 2);
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null && player.isOnline()) {
        AdaptApi.scheduler().runEntity(player, () -> {
          if (getActiveLevel(player) > 0) {
            fire(player, null, player.location(), false);
          }
        });
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.cause() == EntityPotionEffectEvent.Cause.MILK && e.entity() instanceof PlayerRef player
        && getActiveLevel(player) > 0) {
      pausedUntil.put(player.uuid(), AdaptApi.clock().millis() + getConfig().milkPauseMillis);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    dripped.remove(e.player().uuid());
    pausedUntil.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!player.isOnline() || !player.gameMode().isSurvivalLike() || paused(player)
        || preference(player, CommonPreferences.ENABLED) == CommonPreferences.Toggle.OFF) {
      return Outcome.MISSED;
    }
    int slots = byLevel(getConfig().slotsByLevel, use.level());
    double multiplier = byLevel(getConfig().durationMultiplierByLevel, use.level());
    Map<Id, Drip> own = dripped.computeIfAbsent(player.uuid(), (UUID id) -> new HashMap<>());
    forgetTakenOver(player, own);
    Rgb drawn = null;
    for (int attempt = 0; attempt < slots; attempt++) {
      ItemRef bottle = RiftEnderStash.takeOne(player, (ItemRef stack) -> drippable(player, stack, own, slots));
      if (bottle == null) {
        break;
      }
      List<EffectInstance> effects = effects(bottle);
      for (EffectInstance effect : effects) {
        int amplifier = cappedAmplifier(effect);
        int ticks = (int) Math.min(Integer.MAX_VALUE / 2D, Math.round(effect.durationTicks() * multiplier));
        own.put(effect.type(), new Drip(amplifier, ticks));
        player.addEffect(EffectInstance.of(effect.type(), ticks, amplifier));
      }
      returnBottle(player);
      drawn = BrewFx.color(effects);
    }
    if (drawn == null) {
      return Outcome.MISSED;
    }
    Rgb color = drawn;
    Loc at = player.location();
    cue(at, new FxCue(CUE, FxArgs.builder().color("color", color).build()), FxPriority.AMBIENT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.dustRing(color, 0.35D, 6, 0.6F).sound(BOTTLE_EMPTY, 0.4F, 1.2F)
            .sound(CHIME, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  private boolean paused(PlayerRef player) {
    Long until = pausedUntil.get(player.uuid());
    return until != null && AdaptApi.clock().millis() < until;
  }

  /** Drops the record of an effect the player drank over, lost or let run out. */
  private void forgetTakenOver(PlayerRef player, Map<Id, Drip> own) {
    own.entrySet().removeIf((Map.Entry<Id, Drip> entry) -> {
      EffectInstance active = player.effect(entry.getKey());
      return active == null || active.amplifier() != entry.getValue().amplifier()
          || active.durationTicks() > entry.getValue().ticks();
    });
  }

  private boolean needsRefill(PlayerRef player, Id type) {
    EffectInstance active = player.effect(type);
    return active == null || (!active.isInfinite() && active.durationTicks() < getConfig().refillBelowTicks);
  }

  private boolean drippable(PlayerRef player, ItemRef stack, Map<Id, Drip> own, int slots) {
    if (!POTION.equals(stack.type())) {
      return false;
    }
    List<EffectInstance> effects = effects(stack);
    if (effects.isEmpty()) {
      return false;
    }
    RegistryLookup registries = AdaptApi.platform().host().registries();
    Set<String> never = Set.of(getConfig().neverDrip);
    Set<Id> fresh = new HashSet<>();
    boolean wanted = false;
    for (EffectInstance effect : effects) {
      Id type = effect.type();
      PlayerPreference<CommonPreferences.Toggle> control = CONTROLS.get(type);
      if (control == null || effect.isInfinite() || never.contains(type.toString())
          || registries.effectCategory(type) != EffectCategory.BENEFICIAL || registries.isInstantEffect(type)
          || preference(player, control) == CommonPreferences.Toggle.OFF) {
        return false;
      }
      wanted |= needsRefill(player, type);
      if (!own.containsKey(type)) {
        fresh.add(type);
      }
    }
    return wanted && own.size() + fresh.size() <= slots;
  }

  private int cappedAmplifier(EffectInstance effect) {
    for (String capped : getConfig().cappedEffects) {
      if (capped.equals(effect.type().toString())) {
        return Math.min(effect.amplifier(), getConfig().cappedAmplifier);
      }
    }
    return effect.amplifier();
  }

  private static void returnBottle(PlayerRef player) {
    ItemRef empty = AdaptApi.platform().host().items().create(GLASS_BOTTLE);
    if (!RiftEnderStash.store(player, empty)) {
      player.inventory().addItem(empty);
    }
  }

  private static List<EffectInstance> effects(ItemRef potion) {
    Optional<PotionContents> contents = potion.potionContents();
    if (contents.isEmpty()) {
      return List.of();
    }
    List<EffectInstance> effects = new ArrayList<>();
    if (contents.get().potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.get().potion()));
    }
    effects.addAll(contents.get().customEffects());
    return effects;
  }

  private static Map<Id, PlayerPreference<CommonPreferences.Toggle>> controls() {
    Map<Id, PlayerPreference<CommonPreferences.Toggle>> controls = new LinkedHashMap<>();
    for (String name : new String[]{"speed", "strength", "haste", "night_vision", "water_breathing",
        "fire_resistance", "resistance", "regeneration", "jump_boost", "health_boost", "slow_falling",
        "invisibility"}) {
      controls.put(Id.minecraft(name), CommonPreferences.toggle(name.replace('_', '-')));
    }
    return controls;
  }

  @ConfigDescription("Beneficial potions in your ender chest are drunk one by one as their effects run out, and each lasts longer.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Effects that can drip at once at levels 1, 2 and 3.", impact = "Higher values keep more buffs up together.")
    int[] slotsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Multiple of the bottle's listed duration each effect runs for, at levels 1, 2 and 3.", impact = "Higher values stretch each bottle further.")
    double[] durationMultiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Ticks of an effect left when the next bottle is drawn.", impact = "Higher values refill earlier and waste more of the old bottle.")
    int refillBelowTicks = 60;
    @ConfigDoc(value = "Milliseconds the drip stops after milk.", impact = "Higher values leave you bare longer after a cleanse.")
    long milkPauseMillis = 10_000L;
    @ConfigDoc(value = "Effects whose dripped level is limited to cappedAmplifier.", impact = "Removing one lets bottles drip it at their full level.")
    String[] cappedEffects = {"minecraft:resistance", "minecraft:health_boost"};
    @ConfigDoc(value = "Highest level a capped effect drips at, counted from 0 for level I.", impact = "Higher values let capped effects drip stronger.")
    int cappedAmplifier = 0;
    @ConfigDoc(value = "Effects that never drip.", impact = "Adding an effect keeps bottles that carry it in the chest.")
    String[] neverDrip = {"minecraft:absorption"};
  }
}
