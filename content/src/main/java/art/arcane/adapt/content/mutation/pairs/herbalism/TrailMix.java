package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.world.UseTimePort;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.mutation.pairs.CombatTag;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerChangedWorldEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerStopUsingItemEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Herbalism leading Agility, first ability: a Hungry Hippo meal is bitten in a fraction of the time, every meal leaves
 * Slipstream's run bonus at a floor, and on 26.x the bite keeps your sprint. A player hit puts you back on vanilla
 * eating for a while.
 */
public final class TrailMix extends PairAbility<TrailMix.Config> {
  static final String CUE = "trail_mix";
  static final String SPEED_SLOT = "trail-mix";
  static final String STAT_BITES = "herbalism.trail-mix.fast-bites";
  /** Ticks past the bite after which a stamp nobody cleared is taken off anyway. */
  private static final int STAMP_GRACE_TICKS = 10;
  private final Map<UUID, Bite> bites = playerState();
  private final Map<UUID, Long> lastBite = playerState();

  public TrailMix(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("baked_potato"));
    requires(IronStomach.ID, Slipstream.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().biteTicksByLevel, level) * 50L, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().biteSpacingMillisByLevel, level), 1), 2);
    statLore(v, Format.pc(byLevel(getConfig().slipstreamFloorByLevel, level), 0), 3);
  }

  @Override
  public void unregister() {
    for (Bite bite : List.copyOf(bites.values())) {
      end(bite.player());
    }
    super.unregister();
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level <= 0) {
      end(player);
    }
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    ItemRef item = e.item();
    if (!e.startsItemUse() || item == null || item.isEmpty() || !sped(item.type())) {
      return;
    }
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || bites.containsKey(player.uuid())
        || (player.foodLevel() >= 20 && player.gameMode() != GameMode.CREATIVE)) {
      return;
    }
    fire(player, null, player.location(), false, item);
  }

  @Override
  public Outcome run(BlockUse use) {
    ItemRef item = context(ItemRef.class);
    PlayerRef player = use.player();
    if (item == null || pvpLocked(player)) {
      return Outcome.MISSED;
    }
    long now = AdaptApi.clock().millis();
    long spacing = spacing(player, use.level());
    Long last = lastBite.get(player.uuid());
    if (last != null && now - last < spacing) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().biteTicksByLevel, use.level());
    boolean stamped = UseTimePort.current().stampUseEffects(item, getConfig().useSpeedMultiplier, true);
    Bite bite = new Bite(player, item, item.type(), stamped);
    bites.put(player.uuid(), bite);
    lastBite.put(player.uuid(), now);
    if (!stamped) {
      AdaptAttributeService.get().applyTimed(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED,
          getConfig().fallbackSpeedBonus, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks + 2L);
    }
    if (!UseTimePort.current().setUseRemaining(player, ticks)) {
      // Paper sets the active item after the click, so the first try can come a tick early.
      AdaptApi.scheduler().runEntity(player, () -> retry(bite, ticks - 1), 1L);
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (bites.get(player.uuid()) == bite) {
        end(player);
      }
    }, ticks + STAMP_GRACE_TICKS);
    HudStatus.cooldown(player, this, spacing);
    return Outcome.QUIET;
  }

  private void retry(Bite bite, int ticks) {
    PlayerRef player = bite.player();
    if (bites.get(player.uuid()) != bite || UseTimePort.current().setUseRemaining(player, Math.max(1, ticks))) {
      return;
    }
    end(player);
    lastBite.remove(player.uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    ItemRef item = e.item();
    int level = getActiveLevel(player);
    if (level <= 0 || item == null || !sped(item.type()) || !requirementsMet(player)) {
      end(player);
      return;
    }
    Slipstream stream = PairAbility.owned(Slipstream.ID, Slipstream.class);
    if (stream != null) {
      stream.raiseBonus(player.uuid(), byLevel(getConfig().slipstreamFloorByLevel, level));
    }
    Bite bite = bites.get(player.uuid());
    end(player);
    if (bite == null) {
      return;
    }
    addStat(player, STAT_BITES, 1);
    show(player, bite.food());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerStopUsingItemEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDropItemEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerChangedWorldEvent e) {
    end(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    end(e.player());
    lastBite.remove(e.player().uuid());
  }

  /** Takes the bite's sprint stamp or speed modifier off; nothing when no fast bite runs. */
  void end(PlayerRef player) {
    Bite bite = bites.remove(player.uuid());
    if (bite == null) {
      return;
    }
    if (bite.stamped()) {
      UseTimePort.current().clearUseEffects(bite.item());
    } else {
      AdaptAttributeService.get().remove(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED);
    }
  }

  /** A Hippo food outside the excluded list, the meals this ability speeds up. */
  boolean sped(Id food) {
    return HerbalismHungryHippo.isFood(food) && !getConfig().excludedFoods.contains(food.toString());
  }

  /** Whether a player hit within the lock keeps bites at vanilla speed. */
  boolean pvpLocked(PlayerRef player) {
    return CombatTag.since(player, CombatTag.Side.TAKEN, true) < getConfig().pvpLockMillis;
  }

  /** The level's spacing, or the longer player-hit spacing while a player hit is that recent. */
  long spacing(PlayerRef player, int level) {
    long spacing = byLevel(getConfig().biteSpacingMillisByLevel, level);
    return CombatTag.since(player, CombatTag.Side.TAKEN, true) < getConfig().pvpSpacingMillis
        ? Math.max(spacing, getConfig().pvpSpacingMillis) : spacing;
  }

  private void show(PlayerRef player, Id food) {
    Loc feet = player.location();
    Vec3 heading = feet.direction().withY(0D);
    Vec3 back = heading.lengthSquared() < 1.0E-6D ? Vec3.ZERO : heading.normalize().multiply(-0.4D);
    FxArgs args = FxArgs.builder().id("food", food).vector("direction", heading).build();
    HerbalismFidelity.cue(this, feet, CUE, args, FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(food)), 5, back.x(), 1.1D, back.z(), 0.15D, 0.05D)
            .particle(Particles.COMPOSTER, 3, back.x(), 0.2D, back.z(), 0.2D, 0.02D)
            .sound(Sounds.ENTITY_GENERIC_EAT, 0.7F, 1.4F));
  }

  /** A fast bite in progress: the stack that carries the stamp, its food and whether the stamp took. */
  private record Bite(PlayerRef player, ItemRef item, Id food, boolean stamped) {
  }

  @ConfigDescription("Hippo meals are bitten fast, leave your run bonus at a floor and keep your sprint on 26.x.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a fast bite takes at levels 1, 2 and 3; vanilla takes 32.", impact = "Lower values finish meals sooner.")
    int[] biteTicksByLevel = {10, 8, 6};
    @ConfigDoc(value = "Least time between fast bites at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let you eat fast more often.")
    long[] biteSpacingMillisByLevel = {3_000L, 2_500L, 2_000L};
    @ConfigDoc(value = "How long after a player hits you bites stay at vanilla speed, in milliseconds.", impact = "Higher values stop the refill longer under pressure.")
    long pvpLockMillis = 5_000L;
    @ConfigDoc(value = "Spacing between fast bites while a player hit is this recent, in milliseconds.", impact = "Higher values slow the refill after a fight.")
    long pvpSpacingMillis = 6_000L;
    @ConfigDoc(value = "Slipstream run bonus a finished meal leaves at least, at levels 1, 2 and 3, as a share of walking speed.", impact = "Higher values come out of a meal faster.")
    double[] slipstreamFloorByLevel = {0.2D, 0.4D, 0.6D};
    @ConfigDoc(value = "Move speed multiplier while a fast bite lasts on 26.x, where the bite also keeps the sprint.", impact = "Lower values slow you while you eat.")
    double useSpeedMultiplier = 1.0D;
    @ConfigDoc(value = "Speed added while a fast bite lasts where the client cannot sprint while eating, as a multiple of your speed; 4 undoes vanilla's eating slowdown.", impact = "Higher values move you faster while you eat on older servers.")
    double fallbackSpeedBonus = 4.0D;
    @ConfigDoc(value = "Foods that always eat at vanilla speed.", impact = "Listed foods keep their full eating time.")
    List<String> excludedFoods = List.of("minecraft:golden_apple", "minecraft:enchanted_golden_apple",
        "minecraft:chorus_fruit", "minecraft:suspicious_stew", "minecraft:honey_bottle", "minecraft:potion");
  }
}
