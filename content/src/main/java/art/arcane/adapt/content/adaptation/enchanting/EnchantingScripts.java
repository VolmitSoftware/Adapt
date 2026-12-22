package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.world.EnchantLevelPort;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

/**
 * Bonus enchantment levels pair abilities write onto an item (item data {@code adapt:scripted}). Each entry names the
 * enchantment, its bonus, the ability that wrote it and the level of that ability needed, with an optional owner and
 * expiry. An entry is awake only while its carrier meets those terms. Where {@link EnchantLevelPort} is available the
 * stack keeps its base level and a level hook adds the awake bonus; elsewhere {@link #settle} writes base plus bonus
 * onto the stack while awake and the base level while dormant. One enchantment never reads more than
 * {@link #MAX_OVER_VANILLA} past its vanilla maximum from scripts.
 */
public final class EnchantingScripts {
  public static final int MAX_OVER_VANILLA = 2;
  private static final DataKey<String> SCRIPTED_KEY = DataKey.adapt("scripted", DataCodecs.STRING);
  private static final AtomicReference<Subscription> HOOK = new AtomicReference<>();

  private EnchantingScripts() {
  }

  private record Entry(Id enchantment, int base, int bonus, Id source, int neededLevel, @Nullable UUID owner,
                       long expiresAt, boolean awake) {
    Entry withAwake(boolean value) {
      return new Entry(enchantment, base, bonus, source, neededLevel, owner, expiresAt, value);
    }

    Entry withBase(int value) {
      return new Entry(enchantment, value, bonus, source, neededLevel, owner, expiresAt, awake);
    }

    boolean expired(long now) {
      return expiresAt > 0L && now >= expiresAt;
    }

    String write() {
      return enchantment + "|" + base + "|" + bonus + "|" + source + "|" + neededLevel + "|"
          + (owner == null ? "" : owner.toString()) + "|" + expiresAt + "|" + (awake ? "1" : "0");
    }

    static @Nullable Entry read(String raw) {
      String[] parts = raw.split("\\|", -1);
      if (parts.length != 8) {
        return null;
      }
      try {
        return new Entry(Id.parse(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Id.parse(parts[3]),
            Integer.parseInt(parts[4]), parts[5].isEmpty() ? null : UUID.fromString(parts[5]), Long.parseLong(parts[6]),
            parts[7].equals("1"));
      } catch (IllegalArgumentException ignored) {
        return null;
      }
    }
  }

  /**
   * Scripts {@code bonusLevels} onto {@code enchantment}, which {@code item} must already hold, for {@code source} at
   * {@code neededLevel}. {@code owner} limits who wakes it and {@code expiresAt} (epoch millis, 0 for never) when it
   * ends. The same source on the same enchantment replaces its entry. Refused for an ascended enchantment and when
   * other sources already reach the cap. The entry starts dormant; the next {@link #settle} wakes it.
   */
  public static boolean add(ItemRef item, Id enchantment, int bonusLevels, Id source, int neededLevel, @Nullable UUID owner,
                            long expiresAt) {
    if (item == null || item.isEmpty() || bonusLevels <= 0 || EnchantingAscension.ascended(item).contains(enchantment)) {
      return false;
    }
    List<Entry> entries = read(item);
    int base = baseLevel(item, entries, enchantment);
    if (base <= 0) {
      return false;
    }
    int others = 0;
    for (Entry entry : entries) {
      if (entry.enchantment().equals(enchantment) && !entry.source().equals(source)) {
        others += entry.bonus();
      }
    }
    if (base + others >= cap(enchantment)) {
      return false;
    }
    List<Entry> kept = new ArrayList<>();
    for (Entry entry : entries) {
      if (entry.enchantment().equals(enchantment) && entry.source().equals(source)) {
        continue;
      }
      kept.add(entry);
    }
    kept.add(new Entry(enchantment, base, bonusLevels, source, neededLevel, owner, expiresAt, false));
    apply(item, entries, kept);
    return true;
  }

  /** The enchantments {@code item} has script entries for. */
  public static Set<Id> scripted(@Nullable ItemRef item) {
    Set<Id> ids = new LinkedHashSet<>();
    for (Entry entry : read(item)) {
      ids.add(entry.enchantment());
    }
    return ids;
  }

  /** Wakes or sleeps every scripted item in {@code player}'s inventory for {@code player}, dropping expired entries. */
  public static void settle(PlayerRef player) {
    long now = System.currentTimeMillis();
    settle(player.inventory(), (Entry entry) -> wakes(entry, player, now));
  }

  /** Puts every scripted item in {@code inventory} to sleep, for a container or a stack leaving its carrier. */
  public static void sleep(InventoryRef inventory) {
    settle(inventory, (Entry entry) -> false);
  }

  /**
   * Puts {@code item} to sleep in place, so a dropped stack or an anvil result never keeps a script level written on
   * it. Returns whether it changed.
   */
  public static boolean sleep(ItemRef item) {
    return settle(item, (Entry entry) -> false, System.currentTimeMillis());
  }

  /** Clears the record and every script level from {@code item}, as a grindstone does. Returns whether it had any. */
  public static boolean strip(ItemRef item) {
    List<Entry> entries = read(item);
    if (entries.isEmpty()) {
      return false;
    }
    apply(item, entries, List.of());
    return true;
  }

  /** Removes the level hook; the next settle installs it again. */
  public static void unhook() {
    Subscription subscription = HOOK.getAndSet(null);
    if (subscription != null) {
      subscription.cancel();
    }
  }

  static int hookedLevel(ItemRef item, Id enchantment, int level) {
    if (item == null || item.isEmpty() || !item.data().has(SCRIPTED_KEY)) {
      return level;
    }
    List<Entry> entries = read(item);
    return level == baseLevel(item, entries, enchantment) ? written(entries, enchantment, level) : level;
  }

  private static boolean hooked() {
    if (!EnchantLevelPort.current().available()) {
      return false;
    }
    if (HOOK.get() == null) {
      Subscription subscription = EnchantLevelPort.current().onLevel(EnchantingScripts::hookedLevel);
      if (!HOOK.compareAndSet(null, subscription)) {
        subscription.cancel();
      }
    }
    return true;
  }

  private static boolean wakes(Entry entry, PlayerRef carrier, long now) {
    if (entry.expired(now) || (entry.owner() != null && !entry.owner().equals(carrier.uuid()))) {
      return false;
    }
    Adaptation<?> source = AdaptApi.content().adaptation(entry.source()).orElse(null);
    return source != null && source.getActiveLevel(carrier) >= Math.max(1, entry.neededLevel());
  }

  private static void settle(InventoryRef inventory, Predicate<Entry> wake) {
    long now = System.currentTimeMillis();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && item.data().has(SCRIPTED_KEY)) {
        ItemRef settled = item.copy();
        if (settle(settled, wake, now)) {
          inventory.setItem(slot, settled);
        }
      }
    }
  }

  private static boolean settle(ItemRef item, Predicate<Entry> wake, long now) {
    List<Entry> entries = read(item);
    if (entries.isEmpty()) {
      return false;
    }
    List<Entry> next = new ArrayList<>();
    for (Entry entry : entries) {
      if (!entry.expired(now)) {
        next.add(entry.withAwake(wake.test(entry)));
      }
    }
    return apply(item, entries, next);
  }

  /**
   * Moves {@code item} from {@code before} to {@code after}: each scripted enchantment returns to its base when the
   * stack still shows a level the record wrote, entries whose enchantment was changed some other way are dropped, and
   * the awake levels are written unless the level hook adds them. Returns whether the stack changed.
   */
  private static boolean apply(ItemRef item, List<Entry> before, List<Entry> after) {
    boolean hooked = hooked();
    Set<Id> touched = new LinkedHashSet<>();
    before.forEach((Entry entry) -> touched.add(entry.enchantment()));
    after.forEach((Entry entry) -> touched.add(entry.enchantment()));
    Map<Id, Integer> bases = new LinkedHashMap<>();
    for (Id enchantment : touched) {
      int current = item.enchantmentLevel(enchantment);
      int base = baseLevel(item, before, enchantment);
      boolean recorded = before.stream().anyMatch((Entry entry) -> entry.enchantment().equals(enchantment));
      if (recorded && current != base && current != written(before, enchantment, base)) {
        bases.put(enchantment, -1);
        continue;
      }
      bases.put(enchantment, recorded ? base : current);
    }
    List<Entry> kept = new ArrayList<>();
    for (Entry entry : after) {
      int base = bases.getOrDefault(entry.enchantment(), -1);
      if (base > 0) {
        kept.add(entry.withBase(base));
      }
    }
    boolean changed = false;
    for (Map.Entry<Id, Integer> base : bases.entrySet()) {
      if (base.getValue() <= 0) {
        continue;
      }
      int wanted = hooked ? base.getValue() : written(kept, base.getKey(), base.getValue());
      if (item.enchantmentLevel(base.getKey()) != wanted) {
        item.setEnchantment(base.getKey(), wanted);
        changed = true;
      }
    }
    if (!Objects.equals(item.data().get(SCRIPTED_KEY), encode(kept))) {
      write(item, kept);
      changed = true;
    }
    return changed;
  }

  /** The level the awake entries of {@code enchantment} read on top of {@code base}, within the cap. */
  private static int written(List<Entry> entries, Id enchantment, int base) {
    int bonus = 0;
    for (Entry entry : entries) {
      if (entry.awake() && entry.enchantment().equals(enchantment)) {
        bonus += entry.bonus();
      }
    }
    return bonus <= 0 ? base : Math.max(base, Math.min(base + bonus, cap(enchantment)));
  }

  private static int baseLevel(ItemRef item, List<Entry> entries, Id enchantment) {
    for (Entry entry : entries) {
      if (entry.enchantment().equals(enchantment)) {
        return entry.base();
      }
    }
    return item.enchantmentLevel(enchantment);
  }

  private static int cap(Id enchantment) {
    return AdaptApi.platform().host().registries().enchantmentMaxLevel(enchantment) + MAX_OVER_VANILLA;
  }

  private static List<Entry> read(@Nullable ItemRef item) {
    String raw = item == null || item.isEmpty() ? null : item.data().get(SCRIPTED_KEY);
    if (raw == null || raw.isBlank()) {
      return List.of();
    }
    List<Entry> entries = new ArrayList<>();
    for (String part : raw.split(";")) {
      Entry entry = Entry.read(part);
      if (entry != null) {
        entries.add(entry);
      }
    }
    return entries;
  }

  private static @Nullable String encode(List<Entry> entries) {
    if (entries.isEmpty()) {
      return null;
    }
    StringBuilder raw = new StringBuilder();
    for (Entry entry : entries) {
      if (raw.length() > 0) {
        raw.append(';');
      }
      raw.append(entry.write());
    }
    return raw.toString();
  }

  private static void write(ItemRef item, List<Entry> entries) {
    String raw = encode(entries);
    if (raw == null) {
      item.data().remove(SCRIPTED_KEY);
      return;
    }
    item.data().set(SCRIPTED_KEY, raw);
  }
}
