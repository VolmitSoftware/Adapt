package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryFieldNotes;
import art.arcane.adapt.content.adaptation.tragoul.TragoulDeathSense;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.viewer.GlowColor;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TragOul leading Discovery, first ability: Death Sense outlines every hostile and neutral mob in reach, coloured by
 * how many hits of the weapon in hand it would take to kill, for the owner alone. The outlining itself runs in Death
 * Sense's own pipeline and budgets; this ability only says which mobs and in what colour.
 */
public final class Omen extends PairAbility<Omen.Config> {
  private static final Id SOURCE = Id.adapt("tragoul/omen");
  private final Map<UUID, Weapon> weapons = playerState();
  private final Map<UUID, Pings> pings = playerState();
  private Set<Id> neutral = Set.of();
  private Subscription sight = Subscription.NONE;

  public Omen(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ender_eye"));
    requires(TragoulDeathSense.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    Set<Id> types = new HashSet<>();
    for (String type : getConfig().neutralTypes) {
      Id parsed = Id.tryParse(type);
      if (parsed != null) {
        types.add(parsed);
      }
    }
    neutral = Set.copyOf(types);
    sight.cancel();
    sight = TragoulDeathSense.extraTargets(SOURCE, this::colour);
  }

  @Override
  public void unregister() {
    sight.cancel();
    sight = Subscription.NONE;
    weapons.clear();
    pings.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  /** The outline colour for {@code target} as {@code owner} sees it, or null when Omen does not show it. */
  @Nullable GlowColor colour(PlayerRef owner, LivingRef target) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !shown(target)) {
      return null;
    }
    Loc from = owner.location();
    Loc at = target.location();
    double radius = byLevel(getConfig().radiusByLevel, level);
    if (!from.sameWorld(at) || from.distanceSquared(at) > radius * radius) {
      return null;
    }
    int hits = hitsToKill(owner, target);
    GlowColor colour = hits <= 1 ? GlowColor.RED : hits <= getConfig().goldMaxHits ? GlowColor.GOLD : GlowColor.WHITE;
    Pings own = pings.computeIfAbsent(owner.uuid(), (UUID ignored) -> new Pings());
    if (colour == GlowColor.RED) {
      ping(owner, target, own);
    } else {
      own.seen.remove(target.uuid());
    }
    return colour;
  }

  private boolean shown(LivingRef target) {
    if (target instanceof PlayerRef || !target.isValid() || target.isDead() || TargetRules.claimed(target)) {
      return false;
    }
    return target.has(EntityTrait.MONSTER) || target.has(EntityTrait.ENEMY) || target.has(EntityTrait.SLIME)
        || target.has(EntityTrait.SPIDER) || neutral.contains(target.type());
  }

  /** Whole hits of the weapon in hand, with Field Notes against the species, that the mob's health takes. */
  int hitsToKill(PlayerRef owner, LivingRef target) {
    Weapon weapon = weapon(owner);
    double hit = weapon.attack() + EnchantBoost.damageBonus(weapon.item(), target);
    DiscoveryFieldNotes notes = PairAbility.owned(DiscoveryFieldNotes.ID, DiscoveryFieldNotes.class);
    if (notes != null) {
      hit += notes.bonus(owner, target.type());
    }
    double health = target.health() + target.absorption();
    if (!(hit > 0D)) {
      return Integer.MAX_VALUE;
    }
    return (int) Math.min(Integer.MAX_VALUE, Math.max(1D, Math.ceil(health / hit)));
  }

  /**
   * The owner's attack damage and weapon, read on the owner's own thread; a mob inspected on another region thread
   * reads the last such read instead.
   */
  private Weapon weapon(PlayerRef owner) {
    long now = AdaptApi.clock().millis();
    Weapon known = weapons.get(owner.uuid());
    if (AdaptApi.scheduler().owns(owner)) {
      Weapon fresh = read(owner, now);
      weapons.put(owner.uuid(), fresh);
      return fresh;
    }
    if (known == null || now - known.at() > getConfig().weaponReadMillis) {
      AdaptApi.scheduler().runEntity(owner, () -> weapons.put(owner.uuid(), read(owner, AdaptApi.clock().millis())));
    }
    return known == null ? new Weapon(owner.attributeValue(Attributes.ATTACK_DAMAGE), owner.inventory().mainHand(), now)
        : known;
  }

  private static Weapon read(PlayerRef owner, long now) {
    return new Weapon(owner.attributeValue(Attributes.ATTACK_DAMAGE), owner.inventory().mainHand().copy(), now);
  }

  private void ping(PlayerRef owner, LivingRef target, Pings own) {
    long now = AdaptApi.clock().millis();
    Long before = own.seen.put(target.uuid(), now);
    own.seen.values().removeIf((Long at) -> now - at > getConfig().rememberMillis);
    boolean entered = before == null || now - before > getConfig().rememberMillis;
    if (!entered || now - own.lastPing < getConfig().pingSpacingMillis) {
      return;
    }
    own.lastPing = now;
    Loc at = target.location();
    cue(at, new FxCue(TragOulDeclarations.CUE_OMEN, FxArgs.builder().entity("viewer", owner.uuid()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, owner, (FxEmitter fx) -> fx.only(owner)
            .sound(Sounds.BLOCK_SCULK_SENSOR_CLICKING, 0.4F, 1.2F));
  }

  private record Weapon(double attack, ItemRef item, long at) {
  }

  private static final class Pings {
    private final Map<UUID, Long> seen = new ConcurrentHashMap<>();
    private volatile long lastPing;
  }

  @ConfigDescription("Death Sense outlines every hostile and neutral mob around you through walls, coloured by how many hits it has left.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around you in which mobs are outlined at levels 1, 2 and 3.", impact = "Higher values show mobs from further away; Death Sense's own hard limit still applies.")
    double[] radiusByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Most hits of your weapon a mob can have left and still show gold; more hits show white.", impact = "Higher values keep more mobs gold.")
    int goldMaxHits = 3;
    @ConfigDoc(value = "Neutral mob types that are outlined besides the hostile ones.", impact = "Add or remove entries to change which calm mobs show.")
    List<String> neutralTypes = List.of("minecraft:wolf", "minecraft:bee", "minecraft:enderman", "minecraft:polar_bear",
        "minecraft:piglin", "minecraft:zombified_piglin", "minecraft:iron_golem", "minecraft:llama",
        "minecraft:trader_llama", "minecraft:panda", "minecraft:dolphin");
    @ConfigDoc(value = "Shortest time between two one-hit clicks, in milliseconds.", impact = "Higher values make the click rarer in a crowd.")
    long pingSpacingMillis = 2_000L;
    @ConfigDoc(value = "How long a one-hit mob stays known after it was last seen, in milliseconds, before it counts as new again.", impact = "Higher values click less for mobs that flicker in and out of range.")
    long rememberMillis = 5_000L;
    @ConfigDoc(value = "How old the weapon read may be before another thread asks for a fresh one, in milliseconds.", impact = "Lower values follow weapon swaps faster at a little more work.")
    long weaponReadMillis = 500L;
  }
}
