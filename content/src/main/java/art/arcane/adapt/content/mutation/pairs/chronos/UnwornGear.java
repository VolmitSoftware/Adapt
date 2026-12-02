package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.rift.VoidReturn;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemBreakEvent;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Enchanting, first ability: a Second Chance rewind gives enchanted gear back the durability it lost since
 * the mark, and at the top level returns an enchanted item that broke in that time.
 */
public final class UnwornGear extends RecallKit<UnwornGear.Config> {
  private static final Id CUE = Id.adapt("chronos/unworn_gear");

  private static final int MAX_BROKEN = 8;
  private static final long KEEP_BROKEN_MILLIS = 12_000L;
  private static final List<EquipmentSlot> ARMOR = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
  private final RecallWear wear = new RecallWear();
  private final Map<UUID, Deque<Broken>> broken = new ConcurrentHashMap<>();

  public UnwornGear(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("experience_bottle"));
  }

  /** A break, kept with its event so a break another ability already paid for is not returned as well. */
  private record Broken(long at, ItemRef item, PlayerItemBreakEvent source) {
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().restoredByLevel, level), 0), 1);
    statLore(v, Format.pc(level >= getConfig().brokenReturnLevel ? 1D : 0D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    if (e.damage() > 0 && !e.item().enchantments().isEmpty() && getActiveLevel(e.player()) > 0) {
      wear.record(e.player().uuid(), e.item(), e.damage(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemBreakEvent e) {
    PlayerRef player = e.player();
    if (e.item().enchantments().isEmpty() || getActiveLevel(player) < getConfig().brokenReturnLevel) {
      return;
    }
    long now = System.currentTimeMillis();
    Deque<Broken> list = broken.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayDeque<>());
    synchronized (list) {
      list.addLast(new Broken(now, e.item().copyWithAmount(1), e));
      while (list.size() > MAX_BROKEN || now - list.peekFirst().at() > KEEP_BROKEN_MILLIS) {
        list.removeFirst();
      }
    }
  }

  @Override
  protected void arrived(PlayerRef player, Recall recall) {
    fire(player, null, player.location(), false, recall);
  }

  @Override
  protected void forget(UUID player) {
    wear.forget(player);
    broken.remove(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    Recall recall = context(Recall.class);
    if (recall == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double share = byLevel(getConfig().restoredByLevel, use.level());
    PlayerInventoryRef inventory = player.inventory();
    int mended = 0;
    ItemRef main = inventory.mainHand();
    if (mend(player, main, share, recall)) {
      inventory.setMainHand(main);
      mended++;
    }
    ItemRef off = inventory.offHand();
    if (mend(player, off, share, recall)) {
      inventory.setOffHand(off);
      mended++;
    }
    for (EquipmentSlot slot : ARMOR) {
      ItemRef piece = inventory.armor(slot);
      if (mend(player, piece, share, recall)) {
        inventory.setArmor(slot, piece);
        mended++;
      }
    }
    if (use.level() >= getConfig().brokenReturnLevel) {
      mended += returnBroken(player, recall);
    }
    if (mended <= 0) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1.1D, 0D), FxCue.of(CUE), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.ENCHANT, 14, 0, 0.4D, 0, 0.4D, 0.4D));
    return Outcome.INSTANT;
  }

  private boolean mend(PlayerRef player, ItemRef item, double share, Recall recall) {
    if (!ItemKinds.isItem(item) || item.enchantments().isEmpty() || item.damage() <= 0) {
      return false;
    }
    int lost = wear.take(player.uuid(), item, true, recall.markAt(), recall.castAt());
    int restored = Math.min(item.damage(), (int) Math.round(lost * share));
    if (restored <= 0) {
      return false;
    }
    item.setDamage(item.damage() - restored);
    return true;
  }

  private int returnBroken(PlayerRef player, Recall recall) {
    Deque<Broken> list = broken.get(player.uuid());
    if (list == null) {
      return 0;
    }
    List<ItemRef> whole = new ArrayList<>();
    synchronized (list) {
      list.removeIf((Broken entry) -> {
        if (!recall.rewound(entry.at())) {
          return false;
        }
        if (VoidReturn.salvaged(entry.source())) {
          return true;
        }
        ItemRef item = entry.item().copy();
        int lost = wear.take(player.uuid(), item, true, recall.markAt(), recall.castAt());
        item.setDamage(Math.max(0, Math.min(item.maxDamage() - 1, item.maxDamage() - lost)));
        whole.add(item);
        return true;
      });
    }
    for (ItemRef item : whole) {
      if (ChronosFidelity.fly(item, recall.mark().add(0D, 1D, 0D), player)) {
        ChronosFidelity.accent(this, recall.mark().add(0D, 1D, 0D), ChronosCues.RESTORE, FxArgs.EMPTY, player);
      }
      for (ItemRef overflow : player.inventory().addItem(item)) {
        player.world().dropItem(player.location().position(), overflow);
      }
    }
    return whole.size();
  }

  @ConfigDescription("A Second Chance rewind gives enchanted gear back the durability lost since the mark.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the durability enchanted gear lost since the mark that comes back, at levels 1, 2 and 3.", impact = "Higher values give back more durability; 1 undoes all of it.")
    double[] restoredByLevel = {0.33D, 0.66D, 1D};
    @ConfigDoc(value = "First level at which an enchanted item that broke since the mark comes back.", impact = "Lower values return broken items sooner; 4 never returns them.")
    int brokenReturnLevel = 3;
  }
}
