package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.adaptation.excavation.ExcavationMotion;
import art.arcane.adapt.content.adaptation.excavation.upgraded.Landshaper;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.ExcavationDeclarations;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Excavation leading Rift, first ability: what your shovel digs that will not fit in your inventory goes into your
 * ender chest. From level 2 a deep Burrow shaft gives one free blink back to its top: sneak at the bottom. The
 * cooldown belongs to the blink; the overflow is plain item routing and never waits on it.
 */
public final class EnderSpoil extends PairAbility<EnderSpoil.Config> {
  private Subscription riseKey = Subscription.NONE;

  private static final int STORAGE_SLOTS = 36;
  private final ShaftLog shafts = new ShaftLog();

  public EnderSpoil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
    requires(Landshaper.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, level >= getConfig().blinkLevel ? byLevel(getConfig().blinkDepthByLevel, level) : 0, 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (!ItemKinds.isShovel(player.inventory().mainHand()) || getActiveLevel(player) <= 0) {
      return;
    }
    InventoryRef ender = player.enderChest();
    boolean routed = false;
    for (ItemEntityRef drop : new ArrayList<>(e.items())) {
      ItemRef stack = drop.item();
      int room = room(player.inventory(), stack);
      int overflow = stack.amount() - room;
      if (overflow <= 0) {
        continue;
      }
      List<ItemRef> refused = ender.addItem(stack.copyWithAmount(overflow));
      int stored = overflow - amount(refused);
      if (stored <= 0) {
        continue;
      }
      routed = true;
      ExcavationFidelity.flyTo(stack.copyWithAmount(stored), e.block().center(),
          player.location().add(0D, 0.9D, 0D), null);
      if (stored >= stack.amount()) {
        e.items().remove(drop);
        drop.remove();
      } else {
        drop.setItem(stack.copyWithAmount(stack.amount() - stored));
      }
    }
    if (routed) {
      ExcavationFidelity.cue(this, player.location().add(0D, 0.9D, 0D), "ender_ripple", FxArgs.EMPTY,
          FxPriority.AMBIENT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
              .particle(Particles.PORTAL, 6, 0, 0.1D, 0, 0.3D, 0.05D)
              .sound(Sounds.BLOCK_ENDER_CHEST_CLOSE, 0.3F, 1.4F));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level < getConfig().blinkLevel) {
      return;
    }
    BlockRef start = Burrows.sunk(e);
    if (start != null) {
      Burrows.afterDig(player, start, (Burrows.Shaft shaft) -> {
        if (shaft.depth() > byLevel(getConfig().blinkDepthByLevel, getActiveLevel(player))) {
          shafts.put(player, shaft, getConfig().blinkMillis);
          ExcavationFidelity.charge(player, ExcavationMotion.ENDER_RISE, getActiveLevel(player),
              Map.of("depth", (double) shaft.depth(), "speed", 0.6D), 1);
        }
      });
    }
  }

  @Override
  protected void onRuntimeActivated() {
    riseKey = BindingRoute.on(this, ExcavationDeclarations.ENDER_RISE, this::rise);
  }

  @Override
  public void unregister() {
    riseKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (e.isSneaking() && BindingRoute.vanilla(e.player(), ExcavationDeclarations.ENDER_RISE)) {
      rise(e.player());
    }
  }

  private void rise(PlayerRef player) {
    Burrows.Shaft shaft = shafts.inside(player);
    if (shaft != null && shaft.atBottom(player.location()) && getActiveLevel(player) >= getConfig().blinkLevel) {
      fire(player, null, player.location(), false, shaft);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    shafts.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Burrows.Shaft shaft = context(Burrows.Shaft.class);
    PlayerRef player = use.player();
    if (shaft == null) {
      return Outcome.MISSED;
    }
    shafts.forget(player.uuid());
    Loc from = player.location();
    Loc top = new Loc(player.world(), shaft.x() + 0.5D, shaft.topY() + 1D, shaft.z() + 0.5D, from.yaw(), from.pitch());
    if (!MotionLedger.port().available()) {
      player.teleport(top, TeleportCause.PLUGIN);
    }
    player.setFallDistance(0F);
    ExcavationFidelity.cue(this, from, "ender_lift", FxArgs.builder().number("height", top.y() - from.y()).build(),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.PORTAL, 20, 0, 1D, 0, 0.5D, 0.2D)
            .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.2F));
    return Outcome.INSTANT;
  }

  /** How many of {@code stack} still fit in the player's storage slots. */
  static int room(PlayerInventoryRef inventory, ItemRef stack) {
    int max = Math.max(1, stack.maxStackSize());
    int room = 0;
    for (int slot = 0; slot < Math.min(STORAGE_SLOTS, inventory.size()); slot++) {
      ItemRef held = inventory.item(slot);
      if (held == null || held.isEmpty()) {
        room += max;
      } else if (held.isSimilar(stack)) {
        room += Math.max(0, max - held.amount());
      }
      if (room >= stack.amount()) {
        return room;
      }
    }
    return room;
  }

  private static int amount(List<ItemRef> items) {
    int total = 0;
    for (ItemRef item : items) {
      total += item.amount();
    }
    return total;
  }

  @ConfigDescription("Shovel drops that do not fit go to your ender chest; deep Burrow shafts give a blink back to the top.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Level from which a deep shaft gives a blink back to its top.", impact = "Lower values grant the blink sooner; above 3 turns it off.")
    int blinkLevel = 2;
    @ConfigDoc(value = "Shaft depth that must be passed for the blink at levels 1, 2 and 3.", impact = "Lower values give the blink in shallower shafts.")
    int[] blinkDepthByLevel = {8, 8, 6};
    @ConfigDoc(value = "Milliseconds after the dig that the blink waits at the bottom.", impact = "Higher values keep the blink ready longer.")
    long blinkMillis = 120_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
