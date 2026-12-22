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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismEffectMarks;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Brewing, second ability: a harmful effect that lands on the player is removed after a moment, and
 * when a mob, a cloud or someone else's potion caused it the player gets the beneficial opposite for part of its
 * remaining time. Effects other players cause are cleansed and never inverted; the player's own potions and food are
 * ignored.
 */
public final class FermentedGut extends PairAbility<FermentedGut.Config> {
  static final String CUE = "fermented_gut";
  private static final Id HUNGER = Id.minecraft("hunger");
  private static final Map<Id, Id> INVERSES = Map.ofEntries(
      Map.entry(Id.minecraft("poison"), Id.minecraft("regeneration")),
      Map.entry(Id.minecraft("slowness"), Id.minecraft("speed")),
      Map.entry(Id.minecraft("weakness"), Id.minecraft("strength")),
      Map.entry(Id.minecraft("mining_fatigue"), Id.minecraft("haste")),
      Map.entry(Id.minecraft("blindness"), Id.minecraft("night_vision")),
      Map.entry(Id.minecraft("darkness"), Id.minecraft("night_vision")),
      Map.entry(Id.minecraft("wither"), Id.minecraft("absorption")),
      Map.entry(Id.minecraft("nausea"), Id.minecraft("resistance")),
      Map.entry(Id.minecraft("levitation"), Id.minecraft("slow_falling")));
  private static final Set<EntityPotionEffectEvent.Cause> FOREIGN_CAUSES = EnumSet.of(
      EntityPotionEffectEvent.Cause.ATTACK, EntityPotionEffectEvent.Cause.POTION_SPLASH,
      EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.ILLUSION,
      EntityPotionEffectEvent.Cause.UNKNOWN);

  private final Map<UUID, Set<Id>> waiting = new ConcurrentHashMap<>();
  private final Map<UUID, Map<Id, Long>> flippedAt = new ConcurrentHashMap<>();

  public FermentedGut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spider_eye"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().delayTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityPotionEffectEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || e.newEffect() == null
        || e.action() == EntityPotionEffectEvent.Action.REMOVED || e.action() == EntityPotionEffectEvent.Action.CLEARED) {
      return;
    }
    Id type = e.modifiedType();
    int level = getActiveLevel(player);
    if (level <= 0 || !(INVERSES.containsKey(type) || HUNGER.equals(type))
        || getConfig().untouchedEffects.contains(type.toString()) || !FOREIGN_CAUSES.contains(e.cause())) {
      return;
    }
    Origin origin = origin(e, player);
    if (origin == Origin.OWN || !waiting.computeIfAbsent(player.uuid(), (UUID id) -> ConcurrentHashMap.newKeySet()).add(type)) {
      return;
    }
    Origin cleanse = HUNGER.equals(type) && origin == Origin.WORLD ? Origin.PLAYER : origin;
    int delay = byLevel(getConfig().delayTicksByLevel, level);
    cue(player, type, null, false, delay);
    AdaptApi.scheduler().runEntity(player, () -> {
      Set<Id> own = waiting.get(player.uuid());
      if (own != null) {
        own.remove(type);
      }
      fire(player, null, player.location(), false, new Ferment(type, cleanse == Origin.PLAYER));
    }, delay);
  }

  /** Who is behind the effect: the player, another player, or anything else the player did not throw or eat. */
  private static Origin origin(EntityPotionEffectEvent e, PlayerRef player) {
    EntityRef source = e.source();
    if (source == null) {
      return e.cause() == EntityPotionEffectEvent.Cause.UNKNOWN ? Origin.OWN : Origin.WORLD;
    }
    if (source.uuid().equals(player.uuid())) {
      return Origin.OWN;
    }
    return source instanceof PlayerRef ? Origin.PLAYER : Origin.WORLD;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    waiting.remove(e.player().uuid());
    flippedAt.remove(e.player().uuid());
  }

  @Override
  public void unregister() {
    waiting.clear();
    flippedAt.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    Ferment ferment = context(Ferment.class);
    PlayerRef player = use.player();
    if (ferment == null) {
      return Outcome.MISSED;
    }
    EffectInstance harm = player.effect(ferment.type());
    if (harm == null) {
      return Outcome.MISSED;
    }
    if (ferment.cleanseOnly()) {
      player.removeEffect(ferment.type());
      cue(player, ferment.type(), null, true, 0);
      return Outcome.QUIET;
    }
    Id inverse = INVERSES.get(ferment.type());
    if (inverse == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    long now = AdaptApi.clock().tick();
    long gap = byLevel(getConfig().perTypeGapTicksByLevel, level);
    Map<Id, Long> last = flippedAt.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    if (now - last.getOrDefault(ferment.type(), Long.MIN_VALUE / 2) < gap) {
      return Outcome.MISSED;
    }
    int cap = byLevel(getConfig().capTicksByLevel, level);
    int ticks = harm.isInfinite() ? cap
        : Math.max(1, Math.min(cap, (int) (harm.durationTicks() * byLevel(getConfig().shareByLevel, level))));
    int amplifier = Math.min(getConfig().maxInverseAmplifier, harm.amplifier());
    EffectInstance held = player.effect(inverse);
    if (held != null && (held.amplifier() > amplifier || (held.amplifier() == amplifier && held.durationTicks() >= ticks))) {
      return Outcome.MISSED;
    }
    // The helper keeps food strictly above its floor, so one less lets a flip end exactly on foodFloor.
    if (!HerbalismHungryHippo.drain(player, this, getConfig().foodCost, getConfig().foodFloor - 1)) {
      return Outcome.MISSED;
    }
    last.put(ferment.type(), now);
    player.removeEffect(ferment.type());
    HerbalismEffectMarks.mark(player, inverse, System.currentTimeMillis() + ticks * 50L + getConfig().markGraceMillis);
    player.addEffect(EffectInstance.of(inverse, ticks, amplifier));
    HudStatus.cooldown(player, this, gap * 50L);
    cue(player, ferment.type(), inverse, true, 0);
    addStat(player, "herbalism.fermented_gut.flips", 1);
    return Outcome.QUIET;
  }

  private void cue(PlayerRef player, Id from, @Nullable Id to, boolean flip, int ticks) {
    FxArgs.Builder args = FxArgs.builder().id("from", from).flag("flip", flip)
        .integer("ticks", flip ? getConfig().flipCueTicks : Math.max(1, ticks));
    if (to != null) {
      args.id("to", to);
    }
    HerbalismFidelity.cue(this, player, CUE, args.build(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> {
          if (flip) {
            fx.particle(Particles.HAPPY_VILLAGER, 4, 0.3D, 0.6D, 0.3D, 0D, 0.02D)
                .sound(Sounds.BLOCK_BREWING_STAND_BREW, 0.4F, 1.2F).sound(Sounds.ENTITY_PLAYER_BURP, 0.6F, 1F);
          } else {
            fx.particle(Particles.WITCH, 3, 0.3D, 0.6D, 0.3D, 0D, 0.01D);
          }
        });
  }

  private enum Origin {
    OWN, PLAYER, WORLD
  }

  private record Ferment(Id type, boolean cleanseOnly) {
  }

  @ConfigDescription("Harmful effects from mobs, clouds and other people's potions ferment into their beneficial opposite after a moment.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a harmful effect lasts before it is removed or flipped, at levels 1, 2 and 3.", impact = "Lower values clear and flip effects sooner.")
    int[] delayTicksByLevel = {40, 30, 20};
    @ConfigDoc(value = "Share of the harmful effect's remaining time the opposite effect lasts, at levels 1, 2 and 3.", impact = "Higher values give longer buffs.")
    double[] shareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Longest the opposite effect may last, in ticks, at levels 1, 2 and 3.", impact = "Higher values let a long debuff become a longer buff.")
    int[] capTicksByLevel = {300, 400, 600};
    @ConfigDoc(value = "Ticks before the same effect type may flip again, at levels 1, 2 and 3.", impact = "Lower values flip repeated hits more often.")
    long[] perTypeGapTicksByLevel = {400L, 300L, 200L};
    @ConfigDoc(value = "Food points each flip costs.", impact = "Higher values make flipping drain the food bar faster.")
    int foodCost = 2;
    @ConfigDoc(value = "Lowest food level a flip may leave you at.", impact = "Higher values stop flipping sooner when hungry.")
    int foodFloor = 6;
    @ConfigDoc(value = "Highest amplifier the opposite effect may have, 0 being level one.", impact = "Higher values let strong debuffs become strong buffs.")
    int maxInverseAmplifier = 4;
    @ConfigDoc(value = "Ticks the flip cue plays for.", impact = "Purely visual.")
    int flipCueTicks = 14;
    @ConfigDoc(value = "Milliseconds a granted effect stays marked after it should have ended.", impact = "Raise it only if marks drop early on a laggy server.")
    long markGraceMillis = 1_000L;
    @ConfigDoc(value = "Harmful effects left alone, as namespaced ids.", impact = "Add an id to stop that effect being flipped.")
    List<String> untouchedEffects = new ArrayList<>(List.of("minecraft:bad_omen", "minecraft:trial_omen",
        "minecraft:raid_omen", "minecraft:instant_damage"));
  }
}
