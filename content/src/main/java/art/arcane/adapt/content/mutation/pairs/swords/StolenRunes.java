package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Swords leading Enchanting, first ability: a sword hit on a creature in enchanted gear strips one level from its
 * best enchantment for a while and lends that level to your sword for the same time. Players are never robbed: their
 * gear can leave through a death, a quit or a swap before the level is due back.
 */
public final class StolenRunes extends PairAbility<StolenRunes.Config> {
  private static final List<EquipmentSlot> GEAR = List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND,
      EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private static final DataKey<String> LOAN = DataKey.adapt("stolen_runes_loan", DataCodecs.STRING);

  private final Map<String, Long> robbed = new ConcurrentHashMap<>();

  public StolenRunes(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().loanMillisByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().targetCooldownMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    ItemRef held = player.inventory().mainHand();
    if (repay(held, System.currentTimeMillis(), null)) {
      player.inventory().setMainHand(held);
    }
    int level = getActiveLevel(player);
    if (level <= 0 || combat.target() instanceof PlayerRef || best(combat.target()) == null || player.inventory().mainHand().data().has(LOAN)) {
      return;
    }
    Long until = robbed.get(key(player, combat.target()));
    if (until != null && until >= System.currentTimeMillis()) {
      return;
    }
    fire(player, combat.target(), combat.target().location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    settle(e.player(), null);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    settle(e.player(), null);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    PlayerRef player = use.player();
    Rune rune = target == null || target instanceof PlayerRef ? null : best(target);
    ItemRef sword = player.inventory().mainHand();
    if (rune == null || !SwordsKit.isSword(sword) || sword.data().has(LOAN)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    long loanMillis = byLevel(getConfig().loanMillisByLevel, use.level());
    robbed.values().removeIf((Long until) -> until < now);
    robbed.put(key(player, target), now + byLevel(getConfig().targetCooldownMillisByLevel, use.level()));

    ItemRef gear = target.equipment(rune.slot());
    setLevel(gear, rune.enchantment(), rune.level() - 1);
    target.setEquipment(rune.slot(), gear);

    int own = sword.enchantmentLevel(rune.enchantment());
    sword.setEnchantment(rune.enchantment(), own + 1);
    String loan = rune.enchantment() + ";" + own + ";" + (now + loanMillis);
    sword.data().set(LOAN, loan);
    player.inventory().setMainHand(sword);

    int ticks = (int) Math.max(1L, loanMillis / 50L);
    AdaptApi.scheduler().runEntity(target, () -> giveBack(target, rune), ticks);
    AdaptApi.scheduler().runEntity(player, () -> settle(player, loan), ticks + 1);
    if (!FidelityKit.fly(gear, target.location().add(0, 1, 0), player)) {
      fx(target.location().add(0, 1, 0), FxPriority.COMBAT, FxKind.FUNCTIONAL, player)
          .particle(Particles.ENCHANT, 16, 0.3D, 0.5D, 0.3D, 0.6D, 0D);
    }
    return Outcome.lasting(target, ticks);
  }

  /** Puts the stripped level back on the creature's gear when the piece is still the one it was taken from. */
  private static void giveBack(LivingRef target, Rune rune) {
    if (!target.isValid() || target.isDead()) {
      return;
    }
    ItemRef gear = target.equipment(rune.slot());
    if (gear.isEmpty() || !gear.type().equals(rune.item()) || gear.enchantmentLevel(rune.enchantment()) != rune.level() - 1) {
      return;
    }
    gear.setEnchantment(rune.enchantment(), rune.level());
    target.setEquipment(rune.slot(), gear);
  }

  /** Returns every lent level on the player's items whose loan has run out, and the loan {@code due} at once. */
  private static void settle(PlayerRef player, @Nullable String due) {
    if (!player.isOnline()) {
      return;
    }
    long now = System.currentTimeMillis();
    PlayerInventoryRef inventory = player.inventory();
    ItemRef main = inventory.mainHand();
    if (repay(main, now, due)) {
      inventory.setMainHand(main);
    }
    ItemRef off = inventory.offHand();
    if (repay(off, now, due)) {
      inventory.setOffHand(off);
    }
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef item = inventory.item(slot);
      if (repay(item, now, due)) {
        inventory.setItem(slot, item);
      }
    }
  }

  private static boolean repay(@Nullable ItemRef item, long now, @Nullable String due) {
    if (item == null || item.isEmpty()) {
      return false;
    }
    String loan = item.data().get(LOAN);
    if (loan == null) {
      return false;
    }
    String[] parts = loan.split(";");
    if (parts.length != 3) {
      item.data().remove(LOAN.id());
      return true;
    }
    long until;
    int own;
    try {
      own = Integer.parseInt(parts[1]);
      until = Long.parseLong(parts[2]);
    } catch (NumberFormatException error) {
      item.data().remove(LOAN.id());
      return true;
    }
    if (until > now && !loan.equals(due)) {
      return false;
    }
    Id enchantment = Id.tryParse(parts[0]);
    if (enchantment != null) {
      setLevel(item, enchantment, own);
    }
    item.data().remove(LOAN.id());
    return true;
  }

  private static void setLevel(ItemRef item, Id enchantment, int level) {
    if (level <= 0) {
      item.removeEnchantment(enchantment);
    } else {
      item.setEnchantment(enchantment, level);
    }
  }

  /** The highest enchantment level the creature wears or holds, or null when it wears none. */
  private static @Nullable Rune best(LivingRef target) {
    Rune best = null;
    for (EquipmentSlot slot : GEAR) {
      ItemRef gear = target.equipment(slot);
      if (gear == null || gear.isEmpty()) {
        continue;
      }
      for (Map.Entry<Id, Integer> enchantment : gear.enchantments().entrySet()) {
        if (enchantment.getValue() > 0 && (best == null || enchantment.getValue() > best.level())) {
          best = new Rune(slot, gear.type(), enchantment.getKey(), enchantment.getValue());
        }
      }
    }
    return best;
  }

  private static String key(PlayerRef player, LivingRef target) {
    return player.uuid() + ":" + target.uuid();
  }

  private record Rune(EquipmentSlot slot, Id item, Id enchantment, int level) {
  }

  @ConfigDescription("A sword hit strips one enchantment level from a creature's gear and lends it to your sword.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the level stays stripped and lent at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the stolen level longer.")
    long[] loanMillisByLevel = {6_000L, 8_000L, 10_000L};
    @ConfigDoc(value = "Time before the same creature can be robbed again at levels 1, 2 and 3, in milliseconds.", impact = "Lower values let you strip one foe more often.")
    long[] targetCooldownMillisByLevel = {12_000L, 10_000L, 8_000L};
  }
}
