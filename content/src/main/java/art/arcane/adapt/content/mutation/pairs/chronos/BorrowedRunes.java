package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeMod;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.entity.EntityShootBowEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Chronos leading Enchanting, first ability: while a carried Time in a Bottle holds stored time, the enchantments of
 * the item doing the work act past their vanilla maximum. The raise is worked out at event time and never written to
 * an item; stored time drains per item in use.
 */
public final class BorrowedRunes extends PairAbility<BorrowedRunes.Config> {
  static final Id CUE = Id.adapt("chronos/borrowed_runes");
  private static final Id UNBREAKING = Id.minecraft("unbreaking");
  private static final Id PIERCING = Id.minecraft("piercing");
  private static final Id EFFICIENCY = Id.minecraft("efficiency");
  private static final Id HASTE = Id.minecraft("haste");
  private static final Id MODIFIER = Id.adapt("chronos/borrowed_runes");
  private static final Set<Id> PROTECTION_TYPES = Set.of(EnchantBoost.PROTECTION, EnchantBoost.FIRE_PROTECTION,
      EnchantBoost.BLAST_PROTECTION, EnchantBoost.PROJECTILE_PROTECTION, EnchantBoost.FEATHER_FALLING);
  private static final int HASTE_TICKS = 20;
  private static final int ENCHANT_SLOTS = 41;

  private final Map<UUID, Map<String, UseClock>> clocks = new ConcurrentHashMap<>();
  private final Set<UUID> powered = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Long> pulsed = new ConcurrentHashMap<>();

  public BorrowedRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lapis_lazuli"));
  }

  /** Use of one item since it was last charged for. */
  private static final class UseClock {
    private long last;
    private long accrued;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Passive: the event handlers apply the raise, nothing is fired. */
  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + raise(level, false) + (level >= getConfig().doubleRaiseLevel ? " / +" + raise(level, true) : ""), 1);
    statLore(v, Format.duration((long) (byLevel(getConfig().secondsOfUseByLevel, level) * 1000D), 0), 2);
  }

  private int raise(int level, boolean doubled) {
    return doubled && level >= getConfig().doubleRaiseLevel ? getConfig().raise * 2 : getConfig().raise;
  }

  /** The level {@code enchantment} acts at: its own, or the vanilla maximum plus the raise, whichever is higher. */
  private int raised(Id enchantment, int own, int level) {
    if (own <= 0 || !getConfig().raisedEnchantments.contains(enchantment.toString())) {
      return own;
    }
    int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment);
    boolean doubled = getConfig().doubleRaised.contains(enchantment.toString());
    return Math.max(own, Math.min(own, max) + raise(level, doubled));
  }

  private Map<Id, Integer> raisedLevels(ItemRef item, int level) {
    Map<Id, Integer> raised = new HashMap<>();
    if (item != null && !item.isEmpty()) {
      for (Map.Entry<Id, Integer> entry : item.enchantments().entrySet()) {
        raised.put(entry.getKey(), raised(entry.getKey(), entry.getValue(), level));
      }
    }
    return raised;
  }

  private int bottleSlot(PlayerRef player) {
    List<ItemRef> contents = player.inventory().contents();
    for (int slot = 0; slot < contents.size() && slot < ENCHANT_SLOTS; slot++) {
      ItemRef item = contents.get(slot);
      if (item != null && !item.isEmpty() && ChronoTimeBottle.isBindableItem(item) && ChronoTimeBottle.getStoredSeconds(item) > 0D) {
        return slot;
      }
    }
    return -1;
  }

  /**
   * True when {@code key}'s item may act raised for this use: a bottle holds time, and the item's use clock either has
   * not run out or paid its stored second.
   */
  private boolean charge(PlayerRef player, String key, int level) {
    int slot = bottleSlot(player);
    if (slot < 0) {
      powered.remove(player.uuid());
      clearEfficiency(player);
      return false;
    }
    long now = AdaptApi.clock().millis();
    UseClock clock = clocks.computeIfAbsent(player.uuid(), (UUID id) -> new ConcurrentHashMap<>())
        .computeIfAbsent(key, (String k) -> new UseClock());
    synchronized (clock) {
      long gap = now - clock.last;
      clock.accrued += clock.last == 0L || gap > getConfig().idleGapMillis ? getConfig().useMillisPerStrike
          : Math.min(gap, getConfig().idleGapMillis);
      clock.last = now;
      long due = (long) (byLevel(getConfig().secondsOfUseByLevel, level) * 1000D);
      if (clock.accrued >= due) {
        PlayerInventoryRef inventory = player.inventory();
        ItemRef bottle = inventory.item(slot);
        double stored = ChronoTimeBottle.getStoredSeconds(bottle);
        double spent = Math.min(stored, getConfig().storedSecondsPerPeriod);
        ChronoTimeBottle.setStoredSeconds(bottle, stored - spent);
        inventory.setItem(slot, bottle);
        clock.accrued -= due;
      }
    }
    if (powered.add(player.uuid())) {
      cue(player, new FxCue(CUE, FxArgs.builder().flag("first", true).build()), FxPriority.AMBIENT,
          FxKind.AESTHETIC, player, (FxEmitter cueFx) -> cueFx.particle(Particles.ENCHANT, 12, 0, 0.5D, 0, 0.4D, 0.3D)
              .sound(Sounds.BLOCK_ENCHANTMENT_TABLE_USE, 0.5F, 1.2F));
      pulsed.put(player.uuid(), now);
    } else if (now - pulsed.getOrDefault(player.uuid(), 0L) >= getConfig().pulseMillis) {
      pulsed.put(player.uuid(), now);
      cue(player, FxCue.of(CUE), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter cueFx) -> cueFx.particle(Particles.ENCHANT, 4, 0, 0.5D, 0, 0.3D, 0.2D));
    }
    return true;
  }

  private static boolean ranged(ItemRef item) {
    String path = item.type().path();
    return path.equals("bow") || path.equals("crossbow");
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    EntityRef source = e.damager();
    ProjectileRef arrow = source instanceof ProjectileRef projectile ? projectile : null;
    PlayerRef player = arrow != null ? (arrow.shooter() instanceof PlayerRef shooter ? shooter : null)
        : (source instanceof PlayerRef melee ? melee : null);
    int level = player == null ? 0 : getActiveLevel(player);
    if (level <= 0 || target.uuid().equals(player.uuid())) {
      return;
    }
    PlayerInventoryRef inventory = player.inventory();
    ItemRef weapon = inventory.mainHand();
    String key = "main";
    if (arrow != null && !ranged(weapon)) {
      weapon = inventory.offHand();
      key = "off";
    }
    if (weapon == null || weapon.isEmpty()) {
      return;
    }
    boolean againstPlayer = target instanceof PlayerRef;
    double extra = EnchantBoost.damageBonus(raisedLevels(weapon, level), target, arrow, againstPlayer)
        - EnchantBoost.damageBonus(weapon.enchantments(), target, arrow, againstPlayer);
    if (extra > 1.0E-9D && charge(player, key, level)) {
      e.setDamage(e.damage() + extra);
    }
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.ignoreReductions() || e.damage() <= 0D || !(e.entity() instanceof PlayerRef wearer)) {
      return;
    }
    int level = getActiveLevel(wearer);
    if (level <= 0) {
      return;
    }
    double best = 1D;
    String piece = null;
    for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      Map<Id, Integer> worn = wearer.equipment(slot) == null ? Map.of() : wearer.equipment(slot).enchantments();
      for (Id type : PROTECTION_TYPES) {
        int own = worn.getOrDefault(type, 0);
        int gain = own <= 0 ? 0 : protectionRaised(type, own, level) - own;
        if (gain <= 0 || !highest(wearer, type, own)) {
          continue;
        }
        double scale = EnchantBoost.protectionScale(wearer, Map.of(type, gain), e, getConfig().maxExtraProtection);
        if (scale < best) {
          best = scale;
          piece = slot.name();
        }
      }
    }
    if (piece != null && charge(wearer, piece, level)) {
      e.setDamage(e.damage() * best);
    }
  }

  private int protectionRaised(Id type, int own, int level) {
    int max = AdaptApi.platform().host().registries().enchantmentMaxLevel(type);
    int raise = type.equals(EnchantBoost.FEATHER_FALLING) ? getConfig().raise : getConfig().protectionRaise;
    return Math.max(own, Math.min(own, max) + raise);
  }

  /** True when no other worn piece carries {@code type} at a higher level than {@code own}. */
  private static boolean highest(PlayerRef wearer, Id type, int own) {
    for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)) {
      ItemRef item = wearer.equipment(slot);
      if (item != null && !item.isEmpty() && item.enchantmentLevel(type) > own) {
        return false;
      }
    }
    return true;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerItemDamageEvent e) {
    int own = e.item().enchantmentLevel(UNBREAKING);
    int level = getActiveLevel(e.player());
    if (own <= 0 || level <= 0 || e.damage() <= 0) {
      return;
    }
    int more = raised(UNBREAKING, own, level);
    if (more <= own) {
      return;
    }
    double before = own / (own + 1D);
    double after = more / (more + 1D);
    double spared = (after - before) / (1D - before);
    if (ThreadLocalRandom.current().nextDouble() < spared && charge(e.player(), "damage:" + e.item().type(), level)) {
      e.setDamage(0);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityShootBowEvent e) {
    if (!(e.shooter() instanceof PlayerRef player) || !(e.projectile() instanceof ProjectileRef arrow)) {
      return;
    }
    int level = getActiveLevel(player);
    int own = e.bow().enchantmentLevel(PIERCING);
    if (level <= 0 || own <= 0) {
      return;
    }
    int more = raised(PIERCING, own, level);
    if (more > own && charge(player, "shot", level)) {
      arrow.setPierceLevel(arrow.pierceLevel() + (more - own));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    int own = e.item() == null ? 0 : e.item().enchantmentLevel(EFFICIENCY);
    if (level <= 0 || own <= 0) {
      return;
    }
    int more = raised(EFFICIENCY, own, level);
    if (more <= own || !charge(player, "tool", level)) {
      clearEfficiency(player);
      return;
    }
    if (player.hasAttribute(Attributes.MINING_EFFICIENCY)) {
      player.setTransientModifier(Attributes.MINING_EFFICIENCY,
          new AttributeMod(MODIFIER, (double) more * more - (double) own * own, AttributeOperation.ADD_VALUE));
    } else {
      player.addEffect(EffectInstance.of(HASTE, HASTE_TICKS, 0));
    }
  }

  private void clearEfficiency(PlayerRef player) {
    player.removeModifier(Attributes.MINING_EFFICIENCY, MODIFIER);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    clearEfficiency(e.player());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    UUID id = e.player().uuid();
    clocks.remove(id);
    powered.remove(id);
    pulsed.remove(id);
    clearEfficiency(e.player());
  }

  @ConfigDescription("While a carried Time in a Bottle holds stored time, your enchantments act past their vanilla maximum.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Enchantments raised on the held or worn item in use. Protection kinds are raised once for the whole worn set.", impact = "Adding ids raises more enchantments; loot enchantments should stay out.")
    List<String> raisedEnchantments = List.of("minecraft:sharpness", "minecraft:smite", "minecraft:bane_of_arthropods",
        "minecraft:power", "minecraft:impaling", "minecraft:efficiency", "minecraft:feather_falling", "minecraft:unbreaking",
        "minecraft:piercing");
    @ConfigDoc(value = "Enchantments raised twice as far at the double raise level.", impact = "Adding ids doubles the raise on more enchantments.")
    List<String> doubleRaised = List.of("minecraft:sharpness", "minecraft:power", "minecraft:efficiency");
    @ConfigDoc(value = "Levels added past the vanilla maximum.", impact = "Higher values make every raised enchantment stronger.")
    int raise = 1;
    @ConfigDoc(value = "Mutation level from which the double raised list gets two levels.", impact = "Lower values give the double raise sooner.")
    int doubleRaiseLevel = 3;
    @ConfigDoc(value = "Levels the highest worn Protection type gains, once for the whole set.", impact = "Higher values lower damage taken further.")
    int protectionRaise = 1;
    @ConfigDoc(value = "Most extra protection points the worn set can gain from the raise.", impact = "Higher values let Feather Falling count fully.")
    int maxExtraProtection = 3;
    @ConfigDoc(value = "Seconds of use of one item that cost one stored second, at levels 1, 2 and 3.", impact = "Higher values make the raise cheaper to keep up.")
    double[] secondsOfUseByLevel = {20D, 25D, 30D};
    @ConfigDoc(value = "Stored seconds taken each time an item's use period is paid.", impact = "Higher values drain the bottle faster.")
    double storedSecondsPerPeriod = 1D;
    @ConfigDoc(value = "Milliseconds of use one strike, shot, hit taken or block started counts for after a pause.", impact = "Higher values drain stored time faster for short use.")
    long useMillisPerStrike = 1000L;
    @ConfigDoc(value = "Longest gap in milliseconds between uses that still counts as continuous use.", impact = "Higher values charge for idle time between swings.")
    long idleGapMillis = 4000L;
    @ConfigDoc(value = "Milliseconds between the amber pulse cues while the raise is in use.", impact = "Lower values pulse more often.")
    long pulseMillis = 2500L;
  }
}
