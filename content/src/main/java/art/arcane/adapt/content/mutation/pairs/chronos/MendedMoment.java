package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Crafting, third ability: an Hourglass Guard save rewinds the wear your worn armor took in the
 * seconds before the killing blow.
 */
public final class MendedMoment extends GuardSave<MendedMoment.Config> {
  private static final Id CUE = Id.adapt("chronos/mended_moment");

  private static final int MAX_ENTRIES = 64;
  private static final int REPLAY_STEPS = 4;
  private final Map<UUID, Deque<Wear>> wear = new ConcurrentHashMap<>();

  public MendedMoment(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_chestplate"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemDamageEvent e) {
    PlayerRef player = e.player();
    EquipmentSlot slot = armorSlot(e.item());
    if (e.isCancelled() || e.damage() <= 0 || slot == null || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    Deque<Wear> log = wear.computeIfAbsent(player.uuid(), (UUID unused) -> new ArrayDeque<>());
    synchronized (log) {
      prune(log, now - byLevel(getConfig().windowMillisByLevel, getMaxLevel()));
      if (log.size() >= MAX_ENTRIES) {
        log.pollFirst();
      }
      log.addLast(new Wear(slot, e.item().type(), e.damage(), now));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Deque<Wear> log = wear.remove(player.uuid());
    if (log == null) {
      return Outcome.MISSED;
    }
    long since = System.currentTimeMillis() - byLevel(getConfig().windowMillisByLevel, use.level());
    Map<EquipmentSlot, Integer> restore = new EnumMap<>(EquipmentSlot.class);
    synchronized (log) {
      for (Wear entry : log) {
        if (entry.at() >= since) {
          ItemRef worn = player.equipment(entry.slot());
          if (worn != null && entry.type().equals(worn.type())) {
            restore.merge(entry.slot(), entry.amount(), Integer::sum);
          }
        }
      }
    }
    boolean mended = false;
    for (Map.Entry<EquipmentSlot, Integer> entry : restore.entrySet()) {
      ItemRef worn = player.equipment(entry.getKey());
      int repaired = Math.max(0, worn.damage() - entry.getValue());
      if (repaired < worn.damage()) {
        replay(player, entry.getKey(), worn.maxDamage(), worn.damage(), repaired);
        worn.setDamage(repaired);
        player.setEquipment(entry.getKey(), worn);
        mended = true;
      }
    }
    if (!mended) {
      return Outcome.MISSED;
    }
    ChronosFidelity.layer(player, ChronosFidelity.SHIMMER_LAYER, restore.size(), ChronosFidelity.CHRONO, 30);
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 8, 0.3D, 0.6D, 0.3D, 0.02D, 0D)
        .sound(Sounds.BLOCK_ANVIL_USE, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    wear.remove(e.player().uuid());
  }

  /** Counts a mended piece's durability back up on a HUD meter over a short replay. */
  private static void replay(PlayerRef player, EquipmentSlot slot, int max, int from, int to) {
    if (max <= 0 || !ScreenPort.current().renders(player)) {
      return;
    }
    for (int step = 0; step <= REPLAY_STEPS; step++) {
      int left = max - (from - ((from - to) * step / REPLAY_STEPS));
      Runnable show = () -> ChronosFidelity.hud(player, HudWidgets.METER, "mended:" + slot, 20, FxArgs.builder()
          .number(HudWidgets.VALUE, left / (double) max)
          .text(HudWidgets.LABEL, left + "/" + max)
          .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
      if (step == 0) {
        show.run();
      } else {
        AdaptApi.scheduler().runEntity(player, show, step * 4L);
      }
    }
  }

  private static void prune(Deque<Wear> log, long oldest) {
    Iterator<Wear> iterator = log.iterator();
    while (iterator.hasNext() && iterator.next().at() < oldest) {
      iterator.remove();
    }
  }

  private static @Nullable EquipmentSlot armorSlot(ItemRef item) {
    if (ItemKinds.isHelmet(item)) {
      return EquipmentSlot.HEAD;
    }
    if (ItemKinds.isChestplate(item)) {
      return EquipmentSlot.CHEST;
    }
    if (ItemKinds.isLeggings(item)) {
      return EquipmentSlot.LEGS;
    }
    return ItemKinds.isBoots(item) ? EquipmentSlot.FEET : null;
  }

  private record Wear(EquipmentSlot slot, Id type, int amount, long at) {
  }

  @ConfigDescription("An Hourglass Guard save rewinds the wear your armor took in the moments before.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How far back the wear is rewound at levels 1, 2 and 3, in milliseconds.", impact = "Higher values give back more durability.")
    long[] windowMillisByLevel = {5000L, 10000L, 15000L};
  }
}
