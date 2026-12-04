package art.arcane.adapt.content.mutation.pairs.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.Chunks;
import art.arcane.adapt.content.adaptation.architect.ArchitectSupplyLine;
import art.arcane.adapt.content.adaptation.rift.RiftConduit;
import art.arcane.adapt.content.adaptation.rift.RiftCues;
import art.arcane.adapt.content.adaptation.rift.RiftFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataHolder;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rift leading Architect, second ability: the Rift Conduit container you last closed becomes your home supply. When
 * you place the last block of a stack and Supply Line found nothing, your hand refills from that container.
 */
public final class ConduitSupply extends PairAbility<ConduitSupply.Config> {
  private static final Id CUE = Id.adapt("rift/conduit_supply");

  private static final DataKey<String> HOME = DataKey.adapt("rift_conduit_supply_home", DataCodecs.STRING);
  private static final long WINDOW_MILLIS = 60_000L;
  private static final int AFTER_SUPPLY_LINE_TICKS = 2;

  private final Map<UUID, Window> windows = new ConcurrentHashMap<>();

  public ConduitSupply(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
    requires(ArchitectSupplyLine.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().budgetMultiplierByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0) {
      return;
    }
    BlockRef block = player.openContainerBlock().orElse(null);
    RiftConduit conduit = conduit();
    if (block == null || conduit == null || !ownedLink(conduit, block, player)) {
      return;
    }
    player.data().set(HOME, encode(block.location()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    ItemRef hand = e.itemInHand();
    PlayerRef player = e.player();
    if (hand == null || hand.type().isAir() || hand.amount() > 1 || getActiveLevel(player) <= 0) {
      return;
    }
    ItemRef template = hand.copyWithAmount(1);
    Hand slot = e.hand();
    AdaptApi.scheduler().runEntity(player, () -> afterSupplyLine(player, slot, template), AFTER_SUPPLY_LINE_TICKS);
  }

  private void afterSupplyLine(PlayerRef player, Hand slot, ItemRef template) {
    if (!player.isOnline() || !held(player, slot).type().isAir()) {
      return;
    }
    Loc home = home(player);
    if (home == null || !home.sameWorld(player.location())) {
      return;
    }
    fire(player, null, home, false, new Refill(slot, template));
  }

  @Override
  public Outcome run(BlockUse use) {
    Refill refill = context(Refill.class);
    PlayerRef player = use.player();
    Loc home = use.at();
    int allowed = allowed(player, use.level());
    if (refill == null || home == null || allowed <= 0 || !windowOpen(player.uuid(), allowed)) {
      return Outcome.MISSED;
    }
    windows.merge(player.uuid(), new Window(System.currentTimeMillis(), 1),
        (Window old, Window fresh) -> System.currentTimeMillis() - old.start() >= WINDOW_MILLIS ? fresh : new Window(old.start(), old.used() + 1));
    Chunks.load(home, () -> AdaptApi.scheduler().runAt(home, () -> take(player, home, refill)));
    return Outcome.INSTANT;
  }

  private void take(PlayerRef player, Loc home, Refill refill) {
    BlockRef block = home.world().blockAt(home);
    RiftConduit conduit = conduit();
    InventoryRef container = block.container();
    if (conduit == null || container == null || !ownedLink(conduit, block, player)
        || !canAccessChest(player, block.location())) {
      return;
    }
    for (int slot = 0; slot < container.size(); slot++) {
      ItemRef candidate = container.item(slot);
      if (candidate == null || candidate.isEmpty() || !candidate.isSimilar(refill.template())) {
        continue;
      }
      ItemRef pulled = candidate.copy();
      container.clear(slot);
      AdaptApi.scheduler().runEntity(player, () -> deliver(player, refill.slot(), pulled, home));
      return;
    }
  }

  private void deliver(PlayerRef player, Hand slot, ItemRef pulled, Loc home) {
    if (held(player, slot).type().isAir()) {
      if (slot == Hand.OFF_HAND) {
        player.inventory().setOffHand(pulled);
      } else {
        player.inventory().setMainHand(pulled);
      }
    } else {
      for (ItemRef leftover : player.inventory().addItem(pulled)) {
        player.world().dropItemNaturally(player.location().position(), leftover);
      }
    }
    if (RiftFidelity.outOfTear(this, player, pulled)) {
      return;
    }
    cue(player.location().add(0, 1, 0), new FxCue(CUE, RiftCues.facing(player.eyeLocation().direction())),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.REVERSE_PORTAL, 8, 0D, 0.3D, 0D, 0.3D, 0.02D)
        .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.4F, 1.4F));
  }

  private int allowed(PlayerRef player, int level) {
    ArchitectSupplyLine supplyLine = PairAbility.owned(ArchitectSupplyLine.ID, ArchitectSupplyLine.class);
    if (supplyLine == null || !supplyLine.isEnabled()) {
      return 0;
    }
    int supplyLevel = Mutations.level(supplyLine, (Adaptation<?> adaptation) -> adaptation.getActiveLevel(player));
    if (supplyLevel <= 0) {
      return 0;
    }
    int refills = supplyLine.getRefillsPerMinute(supplyLine.getLevelPercent(supplyLevel));
    return (int) Math.floor(refills * byLevel(getConfig().budgetMultiplierByLevel, level));
  }

  private boolean windowOpen(UUID player, int allowed) {
    Window window = windows.get(player);
    return window == null || System.currentTimeMillis() - window.start() >= WINDOW_MILLIS || window.used() < allowed;
  }

  private static boolean ownedLink(RiftConduit conduit, BlockRef block, PlayerRef player) {
    DataHolder data = block.blockEntityData();
    return data != null && conduit.readLink(block) != null && player.uuid().toString().equals(data.get(conduit.ownerKey));
  }

  private static ItemRef held(PlayerRef player, Hand slot) {
    return slot == Hand.OFF_HAND ? player.inventory().offHand() : player.inventory().mainHand();
  }

  private static @Nullable RiftConduit conduit() {
    RiftConduit conduit = PairAbility.owned(RiftConduit.ID, RiftConduit.class);
    return conduit != null && conduit.isEnabled() ? conduit : null;
  }

  private static String encode(Loc location) {
    return location.world().key() + "|" + location.blockX() + "|" + location.blockY() + "|" + location.blockZ();
  }

  private static @Nullable Loc home(PlayerRef player) {
    String raw = player.data().get(HOME);
    String[] parts = raw == null ? new String[0] : raw.split("\\|");
    if (parts.length != 4) {
      return null;
    }
    Id worldKey = Id.tryParse(parts[0]);
    WorldRef world = worldKey == null ? null : AdaptApi.platform().host().world(worldKey);
    if (world == null) {
      return null;
    }
    try {
      return new Loc(world, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
    } catch (NumberFormatException corrupt) {
      return null;
    }
  }

  private record Refill(Hand slot, ItemRef template) {
  }

  private record Window(long start, int used) {
  }

  @ConfigDescription("Your last Rift Conduit container refills your hand when Supply Line has nothing.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Refills from the linked container per minute, as a multiple of Supply Line's own budget, at levels 1, 2 and 3.", impact = "Higher values allow more refills a minute from home.")
    double[] budgetMultiplierByLevel = {1.5D, 2D, 3D};
  }
}
