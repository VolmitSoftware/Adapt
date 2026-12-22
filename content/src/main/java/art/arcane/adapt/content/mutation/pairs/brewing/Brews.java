package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.CloudPort;
import art.arcane.adapt.content.adaptation.brewing.BrewHits;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectCategory;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Who brewed a potion. {@link BrewStamp} writes the stand owner onto every potion with an effect that a stand
 * finishes, copies it onto the cloud a lingering potion leaves, and remembers which effects a player drank from their
 * own brews.
 */
public final class Brews {
  public static final Id INSTANT_HEALTH = Id.minecraft("instant_health");
  public static final Id INSTANT_DAMAGE = Id.minecraft("instant_damage");
  public static final Id REGENERATION = Id.minecraft("regeneration");
  private static final Id GLASS_BOTTLE = Id.minecraft("glass_bottle");
  private static final int HOTBAR = 9;
  private static final int LINGERING_TICKS = 600;
  private static final int SPLASH_MIN_TICKS = 20;
  static final DataKey<String> BREWER = DataKey.adapt("brewed_by", DataCodecs.STRING);
  private static final Map<UUID, Map<Id, Drunk>> DRUNK = new ConcurrentHashMap<>();

  private Brews() {
  }

  /** The player who brewed {@code item}, or null when it carries no stamp. */
  public static @Nullable UUID brewer(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return null;
    }
    return parse(item.data().get(BREWER));
  }

  /** True when {@code player} brewed {@code item}. */
  public static boolean brewedBy(@Nullable ItemRef item, PlayerRef player) {
    return player.uuid().equals(brewer(item));
  }

  /** The player who brewed the potion behind a lingering cloud, or null. */
  public static @Nullable UUID cloudBrewer(@Nullable EntityRef cloud) {
    return cloud == null ? null : parse(cloud.data().get(BREWER));
  }

  /**
   * The player's level in a parent adaptation, counting the level an upgrade lends an original it fused, which reads
   * 0 on its own for a mutated player.
   */
  public static int parentLevel(Adaptation<?> parent, PlayerRef player) {
    return Mutations.level(parent, (Adaptation<?> held) -> held.ownerEffectLevel(player.uuid()));
  }

  /** The player who threw {@code potion} when they also brewed {@code item}, else null. */
  public static @Nullable PlayerRef brewerThrew(ProjectileRef potion, @Nullable ItemRef item) {
    return potion.shooter() instanceof PlayerRef thrower && brewedBy(item, thrower) ? thrower : null;
  }

  /** Writes {@code brewer} onto a potion that has at least one effect; false when nothing was written. */
  public static boolean stamp(@Nullable ItemRef item, UUID brewer) {
    if (item == null || item.isEmpty() || effects(item).isEmpty()) {
      return false;
    }
    if (brewer.toString().equals(item.data().get(BREWER))) {
      return false;
    }
    item.data().set(BREWER, brewer.toString());
    return true;
  }

  static void stampCloud(EntityRef cloud, UUID brewer) {
    cloud.data().set(BREWER, brewer.toString());
  }

  /**
   * Every effect the potion gives: its base potion's effects, with a custom effect of the same type, such as one
   * Lingering Brew lengthened, in place of the base one.
   */
  public static List<EffectInstance> effects(@Nullable ItemRef item) {
    if (item == null || item.isEmpty()) {
      return List.of();
    }
    Optional<PotionContents> contents = item.potionContents();
    return contents.isEmpty() ? List.of() : effects(contents.get());
  }

  /** {@link #effects(ItemRef)} for potion contents. */
  public static List<EffectInstance> effects(PotionContents contents) {
    List<EffectInstance> effects = new ArrayList<>(contents.customEffects());
    if (contents.potion() != null) {
      for (EffectInstance base : AdaptApi.platform().host().registries().potionEffects(contents.potion())) {
        if (effects.stream().noneMatch((EffectInstance custom) -> custom.type().equals(base.type()))) {
          effects.add(base);
        }
      }
    }
    return effects;
  }

  /** True when the effect harms whoever gets it. */
  public static boolean harmful(Id effect) {
    return AdaptApi.platform().host().registries().effectCategory(effect) == EffectCategory.HARMFUL;
  }

  /** True when the effect helps whoever gets it. */
  public static boolean beneficial(Id effect) {
    return AdaptApi.platform().host().registries().effectCategory(effect) == EffectCategory.BENEFICIAL;
  }

  /** True when the effect acts once, as Healing does, instead of lasting. */
  public static boolean instant(Id effect) {
    return AdaptApi.platform().host().registries().isInstantEffect(effect);
  }

  /** True when any effect of the potion is harmful. */
  public static boolean anyHarmful(Collection<EffectInstance> effects) {
    return effects.stream().anyMatch((EffectInstance effect) -> harmful(effect.type()));
  }

  /** True when the potion has an effect and none of them is harmful. */
  public static boolean allHelpful(Collection<EffectInstance> effects) {
    return !effects.isEmpty() && effects.stream().noneMatch((EffectInstance effect) -> harmful(effect.type()));
  }

  /** True when the potion carries any of {@code types}. */
  public static boolean carries(Collection<EffectInstance> effects, Collection<Id> types) {
    return effects.stream().anyMatch((EffectInstance effect) -> types.contains(effect.type()));
  }

  /** {@code effect} with its duration multiplied, keeping instant and endless effects as they are. */
  public static EffectInstance stretched(EffectInstance effect, double multiplier) {
    if (effect.isInfinite() || instant(effect.type())) {
      return effect;
    }
    return withDuration(effect, Math.max(1, (int) Math.round(effect.durationTicks() * multiplier)));
  }

  /** {@code effect} lasting {@code ticks}, keeping its level and flags. */
  public static EffectInstance withDuration(EffectInstance effect, int ticks) {
    return EffectInstance.of(effect.type(), ticks, effect.amplifier()).withAmbient(effect.ambient())
        .withParticles(effect.particles()).withIcon(effect.icon());
  }

  /**
   * Rewrites the potion's custom effects to {@code effects}, keeping its base potion, name and colour. Use it to
   * lengthen effects: a custom effect longer than the base one of the same type wins when it is drunk.
   */
  public static void setEffects(ItemRef item, List<EffectInstance> effects) {
    item.potionContents().ifPresent((PotionContents current) -> item.setPotionContents(current.withCustomEffects(effects)));
  }

  /**
   * Shows a timed brew rule as its registered effect, with an icon and timer, where effects are registered; the
   * caller keeps enforcing the rule.
   */
  public static void mark(LivingRef entity, Id effect, int ticks, int stacks) {
    if (BrewingDeclarations.registered() && ticks > 0) {
      entity.addEffect(EffectInstance.of(effect, ticks, Math.max(0, stacks - 1)));
    }
  }

  /** Draws {@code item} flying from {@code from} to {@code to}; the caller still moves the real item. */
  public static void fly(@Nullable ItemRef item, Loc from, EntityRef to) {
    FlyInPort port = FlyInPort.current();
    if (port.available() && item != null && !item.isEmpty()) {
      port.fly(item.copyWithAmount(1), from, to, FlyInSpec.SINGLE);
    }
  }

  /** Draws {@code item} flying from {@code from} to a place, such as a stand slot. */
  public static void fly(@Nullable ItemRef item, Loc from, Loc to) {
    FlyInPort port = FlyInPort.current();
    if (port.available() && item != null && !item.isEmpty()) {
      port.fly(item.copyWithAmount(1), from, to, FlyInSpec.SINGLE);
    }
  }

  /** Draws a sprite of {@code type} flying from {@code from} to {@code to}. */
  public static void fly(Id type, Loc from, EntityRef to) {
    if (FlyInPort.current().available()) {
      fly(AdaptApi.platform().host().items().create(type, 1), from, to);
    }
  }

  /** A private outline on {@code target} for {@code viewer} only; false where their client draws no marks. */
  public static boolean outline(PlayerRef viewer, String channel, EntityRef target, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return viewer != null && marks.renders(viewer) && marks.entity(channel, target.uuid().toString(), viewer, target,
        MarkStyle.outline(color).seenThroughWalls(), Math.max(1, ticks));
  }

  /** A thin line from {@code from} to {@code to} for {@code viewer} only; false where their client draws no marks. */
  public static boolean thread(PlayerRef viewer, String channel, String key, Loc from, Loc to, Rgb color, int ticks) {
    MarkPort marks = MarkPort.current();
    return viewer != null && marks.renders(viewer) && marks.line(channel, key, viewer, from, to,
        new MarkStyle(color, 0.8F, 1.5F, false, false), Math.max(1, ticks));
  }

  /**
   * Adds every effect, or lengthens the one already running to {@code effect}'s duration when that is longer and of
   * the same or higher level.
   */
  public static void give(LivingRef entity, EffectInstance effect) {
    EffectInstance current = entity.effect(effect.type());
    if (current != null && (current.isInfinite() || (current.amplifier() >= effect.amplifier()
        && current.durationTicks() >= effect.durationTicks()))) {
      return;
    }
    entity.addEffect(effect);
  }

  /** The first of the player's first {@code slots} inventory slots holding a potion they brewed that passes {@code match}, or -1. */
  public static int findBrew(PlayerRef player, int slots, Predicate<List<EffectInstance>> match) {
    int last = Math.min(slots, player.inventory().size());
    for (int slot = 0; slot < last; slot++) {
      ItemRef item = player.inventory().item(slot);
      if (item != null && !item.isEmpty() && brewedBy(item, player) && match.test(effects(item))) {
        return slot;
      }
    }
    return -1;
  }

  /** True when one of the hotbar slots or the off hand holds an item that passes {@code kind}. */
  public static boolean onHotbar(PlayerRef player, Predicate<ItemRef> kind) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < HOTBAR; slot++) {
      if (kind.test(inventory.item(slot))) {
        return true;
      }
    }
    return kind.test(inventory.offHand());
  }

  /** Uses up the potion in {@code slot}: a drinkable bottle leaves a glass bottle, a thrown one is gone. */
  public static void useUp(PlayerRef player, int slot) {
    ItemRef item = player.inventory().item(slot);
    if (item.amount() > 1) {
      item.setAmount(item.amount() - 1);
      player.inventory().setItem(slot, item);
    } else if (Potions.Type.REGULAR.material().equals(item.type())) {
      player.inventory().setItem(slot, AdaptApi.platform().host().items().create(GLASS_BOTTLE, 1));
    } else {
      player.inventory().clear(slot);
    }
  }

  /**
   * Gives {@code entity} every effect at once, as drinking would: Healing heals 4 per level, Harming hurts 6 per
   * level, dealt by {@code source} when one is given, every other effect is added; returns the health Healing gave.
   */
  public static double apply(LivingRef entity, List<EffectInstance> effects, @Nullable EntityRef source) {
    double healed = 0D;
    for (EffectInstance effect : effects) {
      if (INSTANT_HEALTH.equals(effect.type())) {
        double before = entity.health();
        entity.heal(4D * (1 << Math.min(4, effect.amplifier())));
        healed += Math.max(0D, entity.health() - before);
      } else if (INSTANT_DAMAGE.equals(effect.type())) {
        entity.damage(6D * (1 << Math.min(4, effect.amplifier())), Id.minecraft("magic"), source);
      } else if (!instant(effect.type())) {
        give(entity, effect);
      }
    }
    return healed;
  }

  /**
   * {@link #apply} for a brew {@code thrower} spreads: the thrower is skipped, harmful effects reach only targets the
   * thrower may hurt under {@code gate}'s protection rules, and Harming is dealt as the thrower.
   */
  public static void dose(Adaptation<?> gate, PlayerRef thrower, LivingRef target, List<EffectInstance> effects) {
    if (target.uuid().equals(thrower.uuid())) {
      return;
    }
    List<EffectInstance> given;
    if (gate.canDamageTarget(thrower, target)) {
      given = effects;
    } else {
      given = new ArrayList<>(effects.size());
      for (EffectInstance effect : effects) {
        if (!harmful(effect.type())) {
          given.add(effect);
        }
      }
    }
    apply(target, given, thrower);
    BrewHits.record(thrower, target, given);
  }

  /**
   * Breaks a brew at {@code at} without a potion entity, so no splash event is posted. A splash reaches every creature
   * within {@code radius} by {@link #dose} rules, scaled as vanilla scales a splash: a creature at distance d gets
   * {@code 1 - d / radius} of each instant effect's strength and of each lasting effect's length, and a lasting effect
   * left at 20 ticks or less is dropped. A lingering brew applies nothing itself: it leaves a cloud of {@code radius}
   * stamped with the thrower that lives 600 ticks, and returns an empty list. Returns the creatures given anything.
   */
  public static List<LivingRef> burst(Adaptation<?> gate, PlayerRef thrower, Loc at, double radius,
                                      List<EffectInstance> effects, boolean lingering) {
    if (effects.isEmpty() || radius <= 0D) {
      return List.of();
    }
    if (lingering) {
      EntityRef cloud = CloudPort.current().spawnCloud(at, PotionContents.EMPTY.withCustomEffects(effects), radius,
          LINGERING_TICKS, thrower);
      if (cloud != null) {
        stampCloud(cloud, thrower.uuid());
      }
      return List.of();
    }
    boolean harms = anyHarmful(effects);
    List<LivingRef> reached = new ArrayList<>();
    for (EntityRef entity : at.world().nearbyEntities(at.position(), radius, radius / 2D, radius)) {
      if (!(entity instanceof LivingRef target) || target.uuid().equals(thrower.uuid()) || !target.isValid()) {
        continue;
      }
      double distance = at.distance(target.location());
      if (distance >= radius) {
        continue;
      }
      double share = 1D - distance / radius;
      boolean mayHarm = harms && gate.canDamageTarget(thrower, target);
      List<EffectInstance> given = new ArrayList<>(effects.size());
      for (EffectInstance effect : effects) {
        if (harmful(effect.type()) && !mayHarm) {
          continue;
        }
        if (INSTANT_HEALTH.equals(effect.type())) {
          target.heal(4D * (1 << Math.min(4, effect.amplifier())) * share);
          given.add(effect);
        } else if (INSTANT_DAMAGE.equals(effect.type())) {
          target.damage(6D * (1 << Math.min(4, effect.amplifier())) * share, Id.minecraft("magic"), thrower);
          given.add(effect);
        } else if (instant(effect.type())) {
          continue;
        } else if (effect.isInfinite()) {
          give(target, effect);
          given.add(effect);
        } else {
          int ticks = (int) (share * effect.durationTicks() + 0.5D);
          if (ticks > SPLASH_MIN_TICKS) {
            EffectInstance scaled = withDuration(effect, ticks);
            give(target, scaled);
            given.add(scaled);
          }
        }
      }
      if (!given.isEmpty()) {
        BrewHits.record(thrower, target, given);
        reached.add(target);
      }
    }
    return reached;
  }

  /**
   * Effects running on {@code player} that came from a potion they brewed and drank, each only until the tick the
   * drunk effect would have ended, so a beacon or another potion of the same type never keeps it counted.
   */
  public static List<EffectInstance> runningBrews(PlayerRef player) {
    Map<Id, Drunk> drunk = DRUNK.get(player.uuid());
    if (drunk == null || drunk.isEmpty()) {
      return List.of();
    }
    long now = AdaptApi.clock().tick();
    List<EffectInstance> running = new ArrayList<>();
    for (Map.Entry<Id, Drunk> entry : List.copyOf(drunk.entrySet())) {
      EffectInstance effect = player.effect(entry.getKey());
      if (effect == null || now >= entry.getValue().until()) {
        drunk.remove(entry.getKey());
      } else {
        running.add(effect);
      }
    }
    return running;
  }

  /** The effect of type {@code type} as {@code player} drank it from their own brew, while it still counts as running. */
  public static @Nullable EffectInstance ownBrew(PlayerRef player, Id type) {
    Map<Id, Drunk> drunk = DRUNK.get(player.uuid());
    Drunk entry = drunk == null ? null : drunk.get(type);
    if (entry == null) {
      return null;
    }
    if (player.effect(type) == null || AdaptApi.clock().tick() >= entry.until()) {
      drunk.remove(type);
      return null;
    }
    return entry.brewed();
  }

  /** Moves the end of {@code player}'s own running brew of {@code type} to {@code ticks} from now; false when there is none. */
  public static boolean holdBrew(PlayerRef player, Id type, int ticks) {
    if (ownBrew(player, type) == null) {
      return false;
    }
    Map<Id, Drunk> drunk = DRUNK.get(player.uuid());
    Drunk entry = drunk == null ? null : drunk.get(type);
    if (entry == null) {
      return false;
    }
    drunk.put(type, new Drunk(entry.brewed(), AdaptApi.clock().tick() + Math.max(0, ticks)));
    return true;
  }

  static void drank(PlayerRef player, Collection<EffectInstance> effects) {
    Map<Id, Drunk> drunk = DRUNK.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    long now = AdaptApi.clock().tick();
    for (EffectInstance effect : effects) {
      if (!effect.isInfinite() && !instant(effect.type())) {
        drunk.put(effect.type(), new Drunk(effect, now + effect.durationTicks()));
      }
    }
  }

  static void forget(UUID player) {
    DRUNK.remove(player);
  }

  static void clear() {
    DRUNK.clear();
  }

  private record Drunk(EffectInstance brewed, long until) {
  }

  private static @Nullable UUID parse(@Nullable String value) {
    if (value == null || value.isEmpty()) {
      return null;
    }
    try {
      return UUID.fromString(value);
    } catch (IllegalArgumentException e) {
      return null;
    }
  }
}
