package art.arcane.adapt.content.adaptation.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.EnchantLevelPort;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * Soulforged's Ascension: an enchantment grown to its vanilla maximum rises one level past it. The item records which
 * enchantments ascended; the extra level is written on the stack only while a holder carries it ("awake") and taken
 * back off otherwise ("dormant"). An entry whose level no longer matches either state is dropped, so a ground or
 * re-enchanted item never wakes again.
 */
public final class EnchantingAscension {
  private static final DataKey<String> ASCENDED_KEY = DataKey.adapt("ascended", DataCodecs.STRING);
  private static final DataKey<String> GROWN_KEY = DataKey.adapt("soulforged-grown", DataCodecs.STRING);
  private static final AtomicReference<Subscription> HOOK = new AtomicReference<>();

  private EnchantingAscension() {
  }

  public static boolean hasAscension(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && item.data().has(ASCENDED_KEY);
  }

  public static Set<Id> ascended(@Nullable ItemRef item) {
    return read(item, ASCENDED_KEY);
  }

  /** Records that Soulforged grew {@code enchant} on {@code item} to its vanilla maximum. */
  public static void markGrown(ItemRef item, Id enchant) {
    if (EnchantingBooks.readEnchants(item).getOrDefault(enchant, 0) >= maxLevel(enchant)) {
      Set<Id> grown = new LinkedHashSet<>(read(item, GROWN_KEY));
      grown.add(enchant);
      write(item, GROWN_KEY, grown);
    }
  }

  /** The first enchantment that grew to its maximum, may ascend and has not, or null. */
  public static @Nullable Id candidate(ItemRef item, Collection<String> ascendable) {
    Set<Id> grown = read(item, GROWN_KEY);
    Set<Id> done = ascended(item);
    Set<Id> scripted = EnchantingScripts.scripted(item);
    for (Map.Entry<Id, Integer> entry : item.enchantments().entrySet()) {
      Id enchant = entry.getKey();
      int max = maxLevel(enchant);
      if (max > 1 && entry.getValue() == max && grown.contains(enchant) && !done.contains(enchant)
          && !scripted.contains(enchant) && ascendable.contains(enchant.toString())) {
        return enchant;
      }
    }
    return null;
  }

  /**
   * Whether the bonus level is read through the enchantment-level hook: the stack keeps the vanilla maximum and the
   * ascension component says which enchantments read one higher while awake.
   */
  public static boolean hooked() {
    if (!EnchantingCues.registered() || !EnchantLevelPort.current().available()) {
      return false;
    }
    if (HOOK.get() == null) {
      Subscription subscription = EnchantLevelPort.current().onLevel(EnchantingAscension::hookedLevel);
      if (!HOOK.compareAndSet(null, subscription)) {
        subscription.cancel();
      }
    }
    return true;
  }

  /** Removes the level hook; the next {@link #hooked()} installs it again. */
  public static void unhook() {
    Subscription subscription = HOOK.getAndSet(null);
    if (subscription != null) {
      subscription.cancel();
    }
  }

  /** The level {@code enchantment} reads on {@code item}: the written level plus an awake ascension the hook adds. */
  public static int effectiveLevel(ItemRef item, Id enchantment) {
    int level = item.enchantmentLevel(enchantment);
    if (!EnchantingCues.registered() || !EnchantLevelPort.current().available()) {
      return level;
    }
    return hookedLevel(item, enchantment, level);
  }

  static int hookedLevel(ItemRef item, Id enchantment, int level) {
    String raw = EnchantingDeclarations.ASCENSION.read(item).orElse(null);
    if (raw == null || !raw.startsWith("awake:") || level != maxLevel(enchantment)) {
      return level;
    }
    for (String id : raw.substring("awake:".length()).split(",")) {
      if (id.equals(enchantment.toString())) {
        return level + 1;
      }
    }
    return level;
  }

  /** Raises {@code enchant} one past its maximum on {@code item} and records it, awake. */
  public static void ascend(ItemRef item, Id enchant) {
    Set<Id> done = new LinkedHashSet<>(ascended(item));
    done.add(enchant);
    write(item, ASCENDED_KEY, done);
    if (hooked()) {
      mirror(item, done, true);
      return;
    }
    item.setEnchantment(enchant, maxLevel(enchant) + 1);
    relore(item, done);
    mirror(item, done, true);
  }

  /**
   * Writes every ascended enchantment awake (one past maximum) or dormant (at maximum), and drops entries whose level
   * matches neither. Returns whether the stack changed.
   */
  public static boolean settle(ItemRef item, boolean awake) {
    Set<Id> done = ascended(item);
    if (done.isEmpty()) {
      return false;
    }
    if (hooked()) {
      return settleHooked(item, done, awake);
    }
    boolean changed = false;
    Set<Id> kept = new LinkedHashSet<>();
    for (Id enchant : done) {
      int max = maxLevel(enchant);
      int current = item.enchantmentLevel(enchant);
      if (current != max && current != max + 1) {
        changed = true;
        continue;
      }
      kept.add(enchant);
      int wanted = awake ? max + 1 : max;
      if (current != wanted) {
        item.setEnchantment(enchant, wanted);
        changed = true;
      }
    }
    if (kept.size() != done.size()) {
      write(item, ASCENDED_KEY, kept);
      relore(item, kept);
    }
    if (changed) {
      mirror(item, kept, awake);
    }
    return changed;
  }

  private static boolean settleHooked(ItemRef item, Set<Id> done, boolean awake) {
    boolean changed = false;
    Set<Id> kept = new LinkedHashSet<>();
    for (Id enchant : done) {
      int max = maxLevel(enchant);
      int current = item.enchantmentLevel(enchant);
      if (current == max + 1) {
        item.setEnchantment(enchant, max);
        changed = true;
      } else if (current != max) {
        changed = true;
        continue;
      }
      kept.add(enchant);
    }
    if (kept.size() != done.size()) {
      write(item, ASCENDED_KEY, kept);
    }
    String state = EnchantingDeclarations.ASCENSION.read(item).orElse("");
    if (changed || kept.isEmpty() || !state.startsWith(awake ? "awake:" : "dormant:")) {
      mirror(item, kept, awake);
      changed = true;
    }
    return changed;
  }

  /** Clears the record and lore of every ascension on {@code item}, as a grindstone does. Returns whether it had any. */
  public static boolean strip(ItemRef item) {
    if (!hasAscension(item)) {
      return false;
    }
    for (Id enchant : ascended(item)) {
      int max = maxLevel(enchant);
      if (item.enchantmentLevel(enchant) > max) {
        item.setEnchantment(enchant, max);
      }
    }
    item.data().remove(ASCENDED_KEY);
    item.data().remove(GROWN_KEY);
    relore(item, Set.of());
    mirror(item, Set.of(), false);
    return true;
  }

  /**
   * Lowers to its maximum any enchantment on {@code result} above its maximum that the item itself has not ascended,
   * so an anvil cannot copy an ascended level onto other gear. Returns whether it lowered any.
   */
  public static boolean clampForeign(ItemRef result) {
    Set<Id> own = ascended(result);
    boolean changed = false;
    for (Map.Entry<Id, Integer> entry : new ArrayList<>(result.enchantments().entrySet())) {
      int max = maxLevel(entry.getKey());
      if (entry.getValue() > max && !own.contains(entry.getKey())) {
        result.setEnchantment(entry.getKey(), max);
        changed = true;
      }
    }
    return changed;
  }

  private static void relore(ItemRef item, Set<Id> ascended) {
    String prefix = TextFormat.LIGHT_PURPLE + Text.key("adapt.upgrade.enchanting.soulforged.ascended").resolve() + " ";
    List<String> lore = new ArrayList<>();
    for (String line : item.lore()) {
      if (!line.startsWith(prefix)) {
        lore.add(line);
      }
    }
    for (Id enchant : ascended) {
      lore.add(prefix + EnchantingBooks.name(enchant));
    }
    item.setLore(lore);
  }

  /**
   * The ascensions as a component the client reads for the tooltip line and the awake glow: {@code awake:} or
   * {@code dormant:} and the ascended enchantments.
   */
  private static void mirror(ItemRef item, Set<Id> ascended, boolean awake) {
    if (!EnchantingCues.registered()) {
      return;
    }
    if (ascended.isEmpty()) {
      EnchantingDeclarations.ASCENSION.remove(item);
      return;
    }
    EnchantingDeclarations.ASCENSION.write(item, (awake ? "awake:" : "dormant:")
        + ascended.stream().map(Id::toString).collect(Collectors.joining(",")));
  }

  private static Set<Id> read(@Nullable ItemRef item, DataKey<String> key) {
    String raw = item == null || item.isEmpty() ? null : item.data().get(key);
    if (raw == null || raw.isBlank()) {
      return Set.of();
    }
    return Arrays.stream(raw.split(",")).map(Id::parse).collect(Collectors.toCollection(LinkedHashSet::new));
  }

  private static void write(ItemRef item, DataKey<String> key, Set<Id> ids) {
    if (ids.isEmpty()) {
      item.data().remove(key);
      return;
    }
    item.data().set(key, ids.stream().map(Id::toString).collect(Collectors.joining(",")));
  }

  private static int maxLevel(Id enchant) {
    return AdaptApi.platform().host().registries().enchantmentMaxLevel(enchant);
  }
}
