package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.brewing.BrewFx;
import art.arcane.adapt.content.mutation.pairs.brewing.Brews;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityPotionEffectEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Brewing, third ability: harmful effects that reach your raised shield from the front are caught in
 * its rim instead of applied, and your next landed bash or parry pours them all onto that target. Harmful effects on
 * you wear off faster while you block.
 */
public final class AntidoteRim extends ShieldAbility<AntidoteRim.Config> {
  /** Colours a pour cue carries, one argument each. */
  static final int SHOWN_COLORS = 4;
  private static final Set<AntidoteRim> LIVE = ConcurrentHashMap.newKeySet();
  private static final Set<EntityPotionEffectEvent.Cause> CATCHABLE = EnumSet.of(EntityPotionEffectEvent.Cause.POTION_SPLASH,
      EntityPotionEffectEvent.Cause.AREA_EFFECT_CLOUD, EntityPotionEffectEvent.Cause.ATTACK);
  private static final Id CLOUD = Id.minecraft("area_effect_cloud");
  private static final Id MAGIC = Id.minecraft("magic");
  private static final Id BOTTLE_FILL = Id.minecraft("item.bottle.fill");
  private static final Id SPLASH_BREAK = Id.minecraft("entity.splash_potion.break");
  /** Effects a rim poured onto an entity and the tick until which no rim may catch them, as {@code type@tick;...}. */
  private static final DataKey<String> POURED = DataKey.adapt("antidote-rim-poured", DataCodecs.STRING);
  private final Map<UUID, List<Caught>> rims = playerState();
  private final Map<UUID, TaskHandle> decays = playerState();

  public AntidoteRim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("milk_bucket"), Hook.BASH, Hook.PARRY);
    LIVE.add(this);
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
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().capacityByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().pourDurationMultiplier, 1) + "x", 2);
    statLore(v, Format.f(byLevel(getConfig().decayRateByLevel, level), 0) + "x", 3);
  }

  @Override
  public void unregister() {
    LIVE.remove(this);
    for (TaskHandle decay : List.copyOf(decays.values())) {
      decay.cancel();
    }
    decays.clear();
    super.unregister();
  }

  /** Whether any loaded Antidote Rim would catch a harmful brew on the player's raised shield. */
  static boolean catching(PlayerRef p) {
    for (AntidoteRim rim : LIVE) {
      if (rim.usable() && rim.getActiveLevel(p) > 0) {
        return true;
      }
    }
    return false;
  }

  /** What the player's rim holds now, strongest first. */
  List<Caught> held(PlayerRef p) {
    return List.copyOf(rims.getOrDefault(p.uuid(), List.of()));
  }

  private boolean guarding(PlayerRef p) {
    return p.isBlocking() && BlockingShields.held(this, p) && getActiveLevel(p) > 0;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityPotionEffectEvent e) {
    EffectInstance added = e.newEffect();
    if (e.isCancelled() || added == null || !CATCHABLE.contains(e.cause()) || !(e.entity() instanceof PlayerRef p)
        || (e.action() != EntityPotionEffectEvent.Action.ADDED && e.action() != EntityPotionEffectEvent.Action.CHANGED)
        || !Brews.harmful(added.type()) || !guarding(p) || poured(p, added.type())) {
      return;
    }
    EntityRef source = e.source();
    if (source == null || source.uuid().equals(p.uuid()) || !BlockingShields.inFront(p, source)) {
      return;
    }
    e.setCancelled(true);
    hold(p, new Caught(added.type(), added.amplifier(), added.durationTicks(), 0D));
  }

  /** A Harming dose from a thrown potion or a cloud in front of the raised shield is held as one instant entry. */
  @Handle(priority = EventPriority.HIGH)
  public void harming(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.MAGIC || !(e.entity() instanceof PlayerRef p) || !guarding(p)) {
      return;
    }
    EntityRef brew = e.damager();
    List<EffectInstance> effects;
    if (brew instanceof ProjectileRef potion && (Potions.Type.SPLASH.material().equals(potion.type())
        || Potions.Type.LINGERING.material().equals(potion.type()))) {
      effects = Brews.effects(potion.item());
    } else if (CLOUD.equals(brew.type())) {
      effects = Brews.effects(CloudPort.current().contents(brew));
    } else {
      return;
    }
    EffectInstance harming = effects.stream().filter((EffectInstance effect) -> Brews.INSTANT_DAMAGE.equals(effect.type()))
        .findFirst().orElse(null);
    if (harming == null || poured(p, Brews.INSTANT_DAMAGE) || !BlockingShields.inFront(p, brew)) {
      return;
    }
    double damage = e.damage();
    e.setCancelled(true);
    hold(p, new Caught(Brews.INSTANT_DAMAGE, harming.amplifier(), 0, damage));
  }

  private void hold(PlayerRef p, Caught caught) {
    int capacity = byLevel(getConfig().capacityByLevel, getActiveLevel(p));
    List<Caught> rim = rims.computeIfAbsent(p.uuid(), (UUID id) -> new ArrayList<>());
    rim.add(caught);
    rim.sort(Caught.STRONGEST_FIRST);
    while (rim.size() > capacity) {
      rim.removeLast();
    }
    HudStatus.charges(p.uuid(), this, rim.size(), capacity);
    startDecay(p);
    Rgb color = BrewFx.color(caught.type());
    Vec3 face = GuardedSip.rimOffset(p);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_ANTIDOTE_RIM, FxArgs.builder().color("potion", color)
            .integer("held", rim.size()).integer("capacity", capacity).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(color, 0.6F), 5, face.x(), face.y(), face.z(), 0.2D, 0.01D)
            .sound(BOTTLE_FILL, 0.7F, 1.0F));
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    if (!rims.getOrDefault(striker.uuid(), List.of()).isEmpty()) {
      fire(striker, target, target.location(), false);
    }
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && !rims.getOrDefault(defender.uuid(), List.of()).isEmpty()) {
      fire(defender, attacker, attacker.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    List<Caught> rim = rims.remove(p.uuid());
    if (rim == null || rim.isEmpty()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    double stretch = target instanceof PlayerRef ? c.playerPourDurationMultiplier : c.pourDurationMultiplier;
    mark(target, rim, AdaptApi.clock().tick() + c.pourTagTicks);
    List<EffectInstance> given = new ArrayList<>();
    for (Caught caught : rim) {
      if (Brews.INSTANT_DAMAGE.equals(caught.type())) {
        AbilityDamage.deal(target, caught.damage(), p);
        continue;
      }
      EffectInstance effect = EffectInstance.of(caught.type(), Math.max(1, (int) Math.round(caught.ticks() * stretch)),
          caught.amplifier());
      Brews.give(target, effect);
      given.add(effect);
    }
    if (!given.isEmpty()) {
      BrewHits.record(p, target, given);
    }
    HudStatus.charges(p.uuid(), this, 0, byLevel(c.capacityByLevel, use.level()));
    FxArgs.Builder args = FxArgs.builder().integer("count", rim.size());
    for (int i = 0; i < SHOWN_COLORS; i++) {
      args.color("c" + (i + 1), BrewFx.color(rim.get(Math.min(i, rim.size() - 1)).type()));
    }
    double chest = target.height() * 0.6D;
    Rgb first = BrewFx.color(rim.getFirst().type());
    GuardFx.cue(this, target, BlockingDeclarations.CUE_ANTIDOTE_POUR, args.build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx
            .particle(Particles.dust(first, 0.8F), 8, 0D, chest, 0D, 0.35D, 0.04D)
            .sound(SPLASH_BREAK, 0.9F, 1.0F));
    return Outcome.QUIET;
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void raised(PlayerInteractEvent e) {
    ItemRef item = e.item();
    if (e.startsItemUse() && item != null && BlockingShields.isShield(item) && getActiveLevel(e.player()) > 0) {
      startDecay(e.player());
    }
  }

  /** One decay task per holder while the shield is up; it ends itself once the shield is lowered. */
  private void startDecay(PlayerRef p) {
    long period = getConfig().decayPeriodTicks;
    decays.computeIfAbsent(p.uuid(), (UUID id) -> AdaptApi.scheduler().repeatEntity(p, () -> decay(p), period, period,
        () -> decays.remove(id)));
  }

  void decay(PlayerRef p) {
    int level = getActiveLevel(p);
    boolean raised = p.isBlocking() || BlockingShields.isShield(p.activeItem());
    if (!p.isValid() || level <= 0 || !raised) {
      TaskHandle task = decays.remove(p.uuid());
      if (task != null) {
        task.cancel();
      }
      return;
    }
    if (!p.isBlocking()) {
      return;
    }
    int extra = (int) Math.round((byLevel(getConfig().decayRateByLevel, level) - 1D) * getConfig().decayPeriodTicks);
    for (EffectInstance effect : List.copyOf(p.effects())) {
      if (effect.isInfinite() || !Brews.harmful(effect.type())) {
        continue;
      }
      int left = effect.durationTicks() - extra;
      if (left <= 0) {
        p.removeEffect(effect.type());
      } else {
        p.setEffectDuration(effect.type(), left);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    empty(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    empty(e.player());
    TaskHandle task = decays.remove(e.player().uuid());
    if (task != null) {
      task.cancel();
    }
  }

  private void empty(PlayerRef p) {
    if (rims.remove(p.uuid()) != null) {
      HudStatus.charges(p.uuid(), this, 0, byLevel(getConfig().capacityByLevel, Math.max(1, getActiveLevel(p))));
    }
  }

  /** Tags {@code target} so no rim catches the poured effects again before {@code untilTick}. */
  static void mark(LivingRef target, List<Caught> rim, long untilTick) {
    StringBuilder tag = new StringBuilder();
    for (Caught caught : rim) {
      tag.append(caught.type()).append('@').append(untilTick).append(';');
    }
    target.data().set(POURED, tag.toString());
  }

  /** Whether a rim poured {@code type} onto {@code entity} recently enough that no rim may catch it. */
  static boolean poured(LivingRef entity, Id type) {
    String tag = entity.data().getOrDefault(POURED, "");
    if (tag.isEmpty()) {
      return false;
    }
    long now = AdaptApi.clock().tick();
    String key = type + "@";
    for (String entry : tag.split(";")) {
      if (entry.startsWith(key)) {
        try {
          return Long.parseLong(entry.substring(key.length())) >= now;
        } catch (NumberFormatException bad) {
          return false;
        }
      }
    }
    return false;
  }

  /** One caught effect: its type, level and length, or for Harming the damage it would have dealt. */
  record Caught(Id type, int amplifier, int ticks, double damage) {
    static final Comparator<Caught> STRONGEST_FIRST = Comparator.comparingInt(Caught::amplifier)
        .thenComparingDouble(Caught::damage).thenComparingInt(Caught::ticks).reversed();
  }

  @ConfigDescription("Harmful effects that hit your raised shield from the front are caught in its rim and poured onto the next target you bash or parry.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Caught effects the rim holds at levels 1, 2 and 3; the strongest are kept.", impact = "Higher values pour more at once.")
    int[] capacityByLevel = {2, 3, 4};
    @ConfigDoc(value = "Length of a poured effect on a creature, as a multiple of its caught length.", impact = "Higher values keep poured effects on creatures longer.")
    double pourDurationMultiplier = 1.5D;
    @ConfigDoc(value = "Length of a poured effect on a player, as a multiple of its caught length.", impact = "Higher values keep poured effects on players longer.")
    double playerPourDurationMultiplier = 1.0D;
    @ConfigDoc(value = "How many times faster harmful effects on you run out while you block, at levels 1, 2 and 3.", impact = "Higher values clear poisons faster behind the shield.")
    double[] decayRateByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Ticks between decay steps while you block.", impact = "Lower values shorten effects in smaller steps.")
    int decayPeriodTicks = 10;
    @ConfigDoc(value = "Ticks a poured effect stays tagged so no other rim can catch it back.", impact = "Higher values stop bounces for longer.")
    int pourTagTicks = 20;
  }
}
