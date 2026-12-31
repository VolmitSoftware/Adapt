package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.PlatformFamily;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Kinetics leading Enchanting, first ability: a landed mace smash or running spear hit tears the leftmost enchanted
 * book in the hotbar apart and writes it into the ground as a rune circle. The circle does what the book's strongest
 * enchantment does to everything standing in it, for as long as it lasts. One circle per player; a new one replaces it.
 */
public final class TornFolio extends PairAbility<TornFolio.Config> {
  static final Id CUE = Id.adapt("kinetics/torn_folio");
  static final Id SLOWNESS = Id.minecraft("slowness");
  static final Id WEAKNESS = Id.minecraft("weakness");
  static final Id RESISTANCE = Id.minecraft("resistance");
  private static final Id MACE_SMASH = Id.minecraft("mace_smash");
  private static final Id ENCHANTED_BOOK = Id.minecraft("enchanted_book");
  private static final int HOTBAR = 9;
  private final Map<UUID, Circle> circles = new ConcurrentHashMap<>();
  private final Map<UUID, KineticsKit.Run> runs = playerState();

  /** What a book's enchantment does to a circle's ground. */
  enum Family {
    DAMAGE(Set.of("sharpness", "smite", "bane_of_arthropods", "impaling", "power", "density")),
    PROTECTION(Set.of("protection", "blast_protection", "projectile_protection")),
    FIRE(Set.of("fire_aspect", "flame", "fire_protection")),
    PUSH(Set.of("knockback", "punch", "wind_burst")),
    SLOW(Set.of("frost_walker", "depth_strider", "soul_speed", "swift_sneak")),
    THORNS(Set.of("thorns")),
    LOOT(Set.of("looting", "fortune")),
    CURSE(Set.of("binding_curse")),
    WEAK(Set.of());

    private final Set<String> members;

    Family(Set<String> members) {
      this.members = members;
    }

    static Family of(Id enchantment) {
      for (Family family : values()) {
        if (enchantment.isMinecraft() && family.members.contains(enchantment.path())) {
          return family;
        }
      }
      return WEAK;
    }
  }

  /** A circle on the ground: whose it is, where, how wide, until which tick, what it does and at what book level. */
  record Circle(UUID owner, Loc center, double radius, long until, Family family, int level, Set<UUID> inside,
                AtomicInteger pulses) {
  }

  public TornFolio(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("writable_book"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50D, 1), 2);
    statLore(v, Format.duration(cooldownMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      KineticsKit.track(runs, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    circles.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (AdaptApi.platform().host().family() == PlatformFamily.BUKKIT) {
      return;
    }
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      fire(p, e.target(), e.target().location(), false, e);
    }
  }

  /** Spigot posts no smash attempt, so a smash there is read from its mace_smash hit; a running spear hit fires on any server. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || AbilityDamage.dealing() || !(e.damager() instanceof PlayerRef p)
        || !(e.entity() instanceof LivingRef target) || getActiveLevel(p) <= 0) {
      return;
    }
    boolean smash = AdaptApi.platform().host().family() == PlatformFamily.BUKKIT && MACE_SMASH.equals(e.damageType())
        && ItemKinds.isMace(p.inventory().mainHand());
    boolean lance = ItemKinds.isSpear(p.inventory().mainHand()) && KineticsKit.speed(runs, p) >= getConfig().minSpeed;
    if (smash || lance) {
      fire(p, target, target.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    InventoryRef inventory = p.inventory();
    int slot = leftmostBook(inventory);
    if (slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef book = inventory.item(slot);
    Map.Entry<Id, Integer> top = strongest(book);
    if (top == null) {
      return Outcome.MISSED;
    }
    spend(inventory, slot, book);
    Family family = Family.of(top.getKey());
    int level = use.level();
    double radius = byLevel(c.radiusByLevel, level);
    Loc center = use.center();
    long until = AdaptApi.clock().tick() + byLevel(c.durationTicksByLevel, level);
    Circle circle = new Circle(p.uuid(), center, radius, until, family, top.getValue(), ConcurrentHashMap.newKeySet(),
        new AtomicInteger());
    circles.put(p.uuid(), circle);
    schedule(p, circle);
    HudStatus.cooldown(p, this, cooldownMillis(level));
    addStat(p, "kinetics.torn_folio.circles", 1);
    cue(center, new FxCue(CUE, KineticsKit.args(this).integer("family", family.ordinal()).number("radius", radius)
            .integer("ticks", byLevel(c.durationTicksByLevel, level)).build()), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fx) -> fx.ring(Particles.ENCHANT, radius, 32, 0.1D).particle(Particles.ENCHANT, 18, 0D, 0.4D, 0D, 0.6D, 0.5D)
            .dustRing(SkillMaterial.ENCHANTING_INK, radius, 24, 0.9F).sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.8F, 0.9F));
    return Outcome.QUIET;
  }

  private int leftmostBook(InventoryRef inventory) {
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack != null && !stack.isEmpty() && ENCHANTED_BOOK.equals(stack.type()) && !stack.storedEnchantments().isEmpty()) {
        return slot;
      }
    }
    return -1;
  }

  /** The stored enchantment with the highest level; ties go to the lower id so the pick never wanders. */
  private static Map.Entry<Id, Integer> strongest(ItemRef book) {
    Map.Entry<Id, Integer> best = null;
    for (Map.Entry<Id, Integer> entry : book.storedEnchantments().entrySet()) {
      if (best == null || entry.getValue() > best.getValue()
          || entry.getValue().equals(best.getValue()) && entry.getKey().toString().compareTo(best.getKey().toString()) < 0) {
        best = entry;
      }
    }
    return best;
  }

  private static void spend(InventoryRef inventory, int slot, ItemRef book) {
    if (book.amount() <= 1) {
      inventory.setItem(slot, AdaptApi.platform().host().items().empty());
      return;
    }
    book.setAmount(book.amount() - 1);
    inventory.setItem(slot, book);
  }

  private Circle live(UUID owner) {
    Circle circle = circles.get(owner);
    return circle != null && circle.until() > AdaptApi.clock().tick() ? circle : null;
  }

  private void schedule(PlayerRef p, Circle circle) {
    AtomicReference<TaskHandle> handle = new AtomicReference<>();
    long period = Math.max(1, getConfig().pulseTicks);
    handle.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      if (circles.get(circle.owner()) != circle || circle.until() <= AdaptApi.clock().tick() || !p.isOnline() || p.isDead()
          || !isRuntimeRegistered()) {
        circles.remove(circle.owner(), circle);
        TaskHandle task = handle.get();
        if (task != null) {
          task.cancel();
        }
        return;
      }
      pulse(p, circle);
    }, period, period, () -> circles.remove(circle.owner(), circle)));
  }

  private void pulse(PlayerRef p, Circle circle) {
    Config c = getConfig();
    boolean second = circle.pulses().incrementAndGet() % Math.max(1, 20 / Math.max(1, c.pulseTicks)) == 0;
    if (circle.family() == Family.PROTECTION) {
      int amplifier = circle.level() >= c.strongProtectionBookLevel ? 1 : 0;
      protect(p, p, amplifier);
      for (LivingRef pet : KineticsKit.pets(p, circle.center(), circle.radius(), KineticsKit.MAX_CREATURES)) {
        protect(p, pet, amplifier);
      }
      return;
    }
    Set<UUID> now = ConcurrentHashMap.newKeySet();
    for (LivingRef foe : KineticsKit.foes(this, p, circle.center(), circle.radius(), c.maxFoes)) {
      if (!TargetRules.harmable(this, p, foe)) {
        continue;
      }
      now.add(foe.uuid());
      boolean entered = !circle.inside().contains(foe.uuid());
      AdaptApi.scheduler().runEntity(foe, () -> {
        if (foe.isValid() && !foe.isDead()) {
          affect(p, circle, foe, second, entered);
        }
      });
    }
    circle.inside().retainAll(now);
    circle.inside().addAll(now);
  }

  private void protect(PlayerRef p, LivingRef who, int amplifier) {
    who.addEffect(EffectInstance.of(RESISTANCE, getConfig().effectTicks, amplifier));
  }

  private void affect(PlayerRef p, Circle circle, LivingRef foe, boolean second, boolean entered) {
    Config c = getConfig();
    boolean player = foe instanceof PlayerRef;
    double scale = player ? c.playerScale : 1D;
    switch (circle.family()) {
      case FIRE -> {
        if (second && !foe.fireImmune()) {
          foe.setFireTicks(Math.max(foe.fireTicks(), (int) Math.ceil(c.fireTicks * scale)));
        }
      }
      case PUSH -> {
        if (second && (player || TargetRules.movable(p, foe))) {
          push(p, circle, foe, c.pushSpeed * scale);
        }
      }
      case SLOW -> foe.addEffect(EffectInstance.of(SLOWNESS, c.effectTicks, player ? c.slowAmplifier - 1 : c.slowAmplifier));
      case CURSE -> {
        if (entered) {
          if (player || !Roots.apply(this, foe, c.rootTicks, p, 0D)) {
            foe.addEffect(EffectInstance.of(SLOWNESS, c.rootTicks, 0));
          }
        }
      }
      case WEAK -> foe.addEffect(EffectInstance.of(WEAKNESS, (int) Math.ceil(c.effectTicks * scale), 0));
      default -> {
      }
    }
  }

  private void push(PlayerRef p, Circle circle, LivingRef foe, double speed) {
    Vec3 away = foe.location().position().subtract(circle.center().position()).withY(0D);
    Vec3 flat = away.lengthSquared() < 1.0E-6D ? p.location().direction().withY(0D) : away;
    Vec3 dir = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize().multiply(speed);
    foe.setVelocity(foe.velocity().add(dir.x(), getConfig().pushLift, dir.z()));
  }

  /** Foes in a damage circle take more from every source. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof LivingRef victim)) {
      return;
    }
    double best = 0D;
    for (Circle circle : circles.values()) {
      if (circle.family() != Family.DAMAGE || circle.until() <= AdaptApi.clock().tick()
          || !circle.center().sameWorld(victim.location())
          || victim.location().distanceSquared(circle.center()) > circle.radius() * circle.radius()) {
        continue;
      }
      PlayerRef owner = AdaptApi.platform().host().player(circle.owner());
      if (owner == null || !TargetRules.harmable(this, owner, victim)) {
        continue;
      }
      double share = getConfig().vulnPerLevel * circle.level() * (victim instanceof PlayerRef ? getConfig().playerScale : 1D);
      best = Math.max(best, share);
    }
    if (best > 0D) {
      e.setDamage(e.damage() * (1D + best));
    }
  }

  /** A foe inside a thorns circle that hits the owner takes the book's level in damage. */
  @Handle(priority = EventPriority.MONITOR)
  public void onThorns(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || !(e.entity() instanceof PlayerRef owner)
        || !(e.damager() instanceof LivingRef attacker)) {
      return;
    }
    Circle circle = live(owner.uuid());
    if (circle == null || circle.family() != Family.THORNS || !circle.center().sameWorld(attacker.location())
        || attacker.location().distanceSquared(circle.center()) > circle.radius() * circle.radius()
        || !TargetRules.harmable(this, owner, attacker)) {
      return;
    }
    double scale = attacker instanceof PlayerRef ? getConfig().playerScale : 1D;
    AbilityDamage.deal(attacker, circle.level() * getConfig().thornsPerLevel * scale, owner);
  }

  /** Natural creatures that die in a loot circle drop as if Looting III had killed them. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    LivingRef victim = e.entity();
    Circle circle = killer == null ? null : live(killer.uuid());
    if (circle == null || circle.family() != Family.LOOT || victim instanceof PlayerRef
        || !circle.center().sameWorld(victim.location())
        || victim.location().distanceSquared(circle.center()) > circle.radius() * circle.radius()
        || Mutations.farmed(killer, victim) || e.lootingLevel() >= getConfig().lootingLevel) {
      return;
    }
    e.setLootingLevel(getConfig().lootingLevel);
  }

  @ConfigDescription("A landed mace smash or running spear hit tears the leftmost enchanted book in your hotbar into a rune circle that applies the book's strongest enchantment to everything inside.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the rune circle at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of the crowd.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long the circle lasts at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the effect on the ground longer.")
    int[] durationTicksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Extra damage foes in a damage circle take from every source, per level of the book, as a fraction.", impact = "Higher values make damage books hit harder.")
    double vulnPerLevel = 0.08D;
    @ConfigDoc(value = "Share of the circle's strength that players feel; players are never rooted.", impact = "Higher values make circles hit players harder.")
    double playerScale = 0.5D;
    @ConfigDoc(value = "Slowest horizontal speed that counts a spear hit as running, in blocks per tick.", impact = "Higher values need a faster run.")
    double minSpeed = 0.18D;
    @ConfigDoc(value = "Ticks between circle pulses.", impact = "Lower values apply statuses and entries more smoothly at more cost.")
    int pulseTicks = 10;
    @ConfigDoc(value = "Book level from which a protection circle gives Resistance II instead of I.", impact = "Lower values give strong protection to weaker books.")
    int strongProtectionBookLevel = 4;
    @ConfigDoc(value = "Ticks a status from the circle lasts after each pulse.", impact = "Higher values let statuses linger after a foe leaves.")
    int effectTicks = 30;
    @ConfigDoc(value = "Ticks of fire set on each foe every second in a fire circle.", impact = "Higher values burn foes longer.")
    int fireTicks = 60;
    @ConfigDoc(value = "Horizontal speed a push circle throws foes outward each second, in blocks per tick.", impact = "Higher values throw foes farther.")
    double pushSpeed = 0.9D;
    @ConfigDoc(value = "Upward speed added to a pushed foe, in blocks per tick.", impact = "Higher values lift foes higher.")
    double pushLift = 0.25D;
    @ConfigDoc(value = "Slowness amplifier of a slow circle; players get one less.", impact = "Higher values slow foes more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks a creature is rooted each time it enters a curse circle; players are slowed instead.", impact = "Higher values hold entrants longer.")
    int rootTicks = 20;
    @ConfigDoc(value = "Damage a foe takes per level of the book when it hits you inside a thorns circle.", impact = "Higher values punish attackers harder.")
    double thornsPerLevel = 1D;
    @ConfigDoc(value = "Looting level natural creatures killed in a loot circle drop at.", impact = "Higher values drop more.")
    int lootingLevel = 3;
    @ConfigDoc(value = "Most creatures one circle affects at once.", impact = "Higher values cover bigger crowds.")
    int maxFoes = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
