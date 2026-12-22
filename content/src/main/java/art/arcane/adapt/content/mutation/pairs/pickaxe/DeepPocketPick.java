package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.api.world.FlyInPort;
import art.arcane.adapt.api.world.FlyInSpec;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockDropItemEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pickaxes leading Rift, first ability: pickaxe drops that do not fit your inventory go to your ender chest, and a
 * Veinminer chain pulls the loose drops around its blocks in as well.
 */
public final class DeepPocketPick extends PairAbility<DeepPocketPick.Config> {
  static final FlyInSpec STOW = FlyInSpec.SINGLE.endingAt(FlyInSpec.FlightEnd.POINT);
  static final int STOW_TICKS = STOW.travelTicks() + 2;
  private static final Rgb SLIT = Rgb.of(0x2A1A3A);
  private static final int MAX_VEIN_SPOTS = 64;
  private final Map<UUID, List<Loc>> veins = new ConcurrentHashMap<>();

  public DeepPocketPick(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shulker_shell"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().pullRadiusByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockDropItemEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || e.items().isEmpty() || !ItemKinds.isPickaxe(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, e.block().center(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (e.protectionProbe()) {
      return;
    }
    PlayerRef player = e.player();
    if (!PickaxeSignals.veinBreak(e) || getActiveLevel(player) <= 0) {
      return;
    }
    List<Loc> spots = veins.computeIfAbsent(player.uuid(), (UUID id) -> new ArrayList<>());
    if (spots.isEmpty()) {
      AdaptApi.scheduler().runEntity(player, () -> pull(player), 2);
    }
    if (spots.size() < MAX_VEIN_SPOTS) {
      spots.add(e.block().center());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    veins.remove(e.player().uuid());
  }

  private void pull(PlayerRef player) {
    List<Loc> spots = veins.remove(player.uuid());
    if (spots != null && !spots.isEmpty()) {
      fire(player, null, spots.getFirst(), false, new Vein(spots));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockDropItemEvent drops = context(BlockDropItemEvent.class);
    if (drops != null) {
      return overflow(player, drops) > 0 ? landed(player) : Outcome.MISSED;
    }
    Vein vein = context(Vein.class);
    if (vein == null) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().pullRadiusByLevel, use.level());
    int moved = 0;
    for (Loc spot : vein.spots()) {
      for (EntityRef entity : spot.world().nearbyEntities(spot.position(), radius, radius, radius)) {
        if (entity instanceof ItemEntityRef item && canSnatchItem(player, item) && stash(player, item)) {
          moved++;
        }
      }
    }
    return moved > 0 ? landed(player) : Outcome.MISSED;
  }

  private static int overflow(PlayerRef player, BlockDropItemEvent e) {
    int moved = 0;
    Iterator<ItemEntityRef> items = e.items().iterator();
    while (items.hasNext()) {
      ItemEntityRef entity = items.next();
      ItemRef stack = entity.item();
      int left = player.inventory().remainingAfterAdd(stack);
      if (left <= 0) {
        continue;
      }
      List<ItemRef> refused = player.enderChest().addItem(stack.copyWithAmount(left));
      int stored = left - amount(refused);
      if (stored <= 0) {
        continue;
      }
      moved++;
      if (FlyInPort.current().available()) {
        FlyInPort.current().fly(stack.copyWithAmount(stored), entity.location(), tear(player), STOW);
      }
      if (stored >= stack.amount()) {
        items.remove();
        entity.remove();
      } else {
        entity.setItem(stack.copyWithAmount(stack.amount() - stored));
      }
    }
    return moved;
  }

  /** Where the overflow tear opens: 1.0 up, 0.45 to the main-hand side and 0.5 forward of the feet, in view. */
  static Loc tear(PlayerRef player) {
    Vec3 look = player.location().direction().withY(0D);
    Vec3 forward = look.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
    Vec3 side = FxAnchors.side(player, Hand.MAIN_HAND);
    return player.location().add(side.multiply(0.45D).add(forward.multiply(0.5D)).add(0D, 1D, 0D));
  }

  private static boolean stash(PlayerRef player, ItemEntityRef item) {
    InventoryRef chest = player.enderChest();
    ItemRef stack = item.item();
    List<ItemRef> refused = chest.addItem(stack.copy());
    int left = amount(refused);
    if (left >= stack.amount()) {
      return false;
    }
    if (FlyInPort.current().available()) {
      FlyInPort.current().fly(stack.copyWithAmount(stack.amount() - left), item.location(), tear(player), STOW);
    }
    if (left <= 0) {
      item.remove();
    } else {
      item.setItem(stack.copyWithAmount(left));
    }
    return true;
  }

  private static int amount(List<ItemRef> items) {
    int total = 0;
    for (ItemRef item : items) {
      total += item.amount();
    }
    return total;
  }

  private Outcome landed(PlayerRef player) {
    Loc at = tear(player);
    cue(at, new FxCue(PickaxesDeclarations.CUE_ENDER_STOW, FxArgs.builder().integer("ticks", STOW_TICKS)
            .vector("facing", player.location().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.REVERSE_PORTAL, 4, 0, 0, 0, 0.1D, 0.02D)
            .particle(Particles.dust(SLIT, 0.5F), 2, 0, 0, 0, 0.05D, 0D)
            .sound(Sounds.BLOCK_ENDER_CHEST_OPEN, 0.3F, 1.5F));
    return Outcome.INSTANT;
  }

  record Vein(List<Loc> spots) {
  }

  @ConfigDescription("Pickaxe drops that do not fit your inventory go to your ender chest, and vein drops are pulled in.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius around each vein block that loose drops are pulled from at levels 1, 2 and 3.", impact = "Higher values catch drops that scattered farther.")
    double[] pullRadiusByLevel = {2D, 3D, 4D};
  }
}
