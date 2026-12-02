package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCurseCleansing;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingGrindstones;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Enchanting leading Hunter, third ability: each focused hit you land in a row on a mob in enchanted gear raises the
 * chance its death siphons one of those enchantments into a book.
 */
public final class SiphonFocus extends PairAbility<SiphonFocus.Config> {
  private static final Rgb SIPHON = new Rgb(170, 110, 240);
  private static final EquipmentSlot[] GEAR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
      EquipmentSlot.FEET, EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND};

  private final Map<UUID, Focus> focus = new ConcurrentHashMap<>();

  public SiphonFocus(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("spyglass"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().chancePerStackByLevel, level), 0), 1);
    statLore(v, Format.pc(getConfig().maximumChance, 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || getActiveLevel(player) <= 0 || enchantments(victim).isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    Focus last = focus.get(player.uuid());
    int stacks = last != null && last.target().equals(victim.uuid()) && now - last.at() <= getConfig().decayMillis ? last.stacks() + 1 : 1;
    focus.put(player.uuid(), new Focus(victim.uuid(), stacks, now));
    EnchantingCues.play(this, victim.location().add(0, victim.height() * 0.5D, 0), EnchantingDeclarations.CUE_GEAR_GLYPHS,
        FxArgs.builder().integer("count", Math.min(2 + stacks * 2, 16)).build(), FxPriority.COMBAT, player,
        (FxEmitter ignored) -> {
        });
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Focus held = killer == null ? null : focus.get(killer.uuid());
    if (e.platformCancelled() || held == null || !held.target().equals(e.entity().uuid()) || getActiveLevel(killer) <= 0) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    Focus held = focus.remove(use.player().uuid());
    if (e == null || held == null) {
      return Outcome.MISSED;
    }
    double chance = Math.min(getConfig().maximumChance, held.stacks() * byLevel(getConfig().chancePerStackByLevel, use.level()));
    List<Map.Entry<Id, Integer>> enchants = enchantments(e.entity());
    if (enchants.isEmpty() || ThreadLocalRandom.current().nextDouble() >= chance) {
      return Outcome.MISSED;
    }
    Map.Entry<Id, Integer> picked = enchants.get(ThreadLocalRandom.current().nextInt(enchants.size()));
    ItemRef book = EnchantingGrindstones.book(picked.getKey(), picked.getValue());
    if (book == null) {
      return Outcome.MISSED;
    }
    e.drops().add(book);
    EnchantingCues.play(this, e.entity().location().add(0, 1D, 0), EnchantingDeclarations.CUE_SIPHON_BOOK, FxArgs.EMPTY, FxPriority.COMBAT, use.player(),
        (FxEmitter fx) -> TradeLooks.glyphsRig(this, e.entity().location(), 0.75D, 0.3D, 1.2D, true, 10, SIPHON,
            FxKind.AESTHETIC, use.player()));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    focus.remove(e.player().uuid());
  }

  private static List<Map.Entry<Id, Integer>> enchantments(LivingRef mob) {
    List<Map.Entry<Id, Integer>> found = new ArrayList<>();
    for (EquipmentSlot slot : GEAR) {
      ItemRef worn = mob.equipment(slot);
      if (worn == null || worn.isEmpty()) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchant : worn.enchantments().entrySet()) {
        if (!EnchantingCurseCleansing.isCurse(enchant.getKey())) {
          found.add(Map.entry(enchant.getKey(), enchant.getValue()));
        }
      }
    }
    return found;
  }

  private record Focus(UUID target, int stacks, long at) {
  }

  @ConfigDescription("Focused hits in a row on a mob in enchanted gear raise the chance its death drops a siphoned book.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Book chance each focused hit adds at levels 1, 2 and 3.", impact = "Higher values siphon books sooner.")
    double[] chancePerStackByLevel = {0.05D, 0.08D, 0.12D};
    @ConfigDoc(value = "Highest book chance focus can reach.", impact = "Higher values allow surer siphons.")
    double maximumChance = 0.4D;
    @ConfigDoc(value = "Milliseconds between hits before the focus is lost.", impact = "Higher values forgive slower hits.")
    long decayMillis = 4_000L;
  }
}
