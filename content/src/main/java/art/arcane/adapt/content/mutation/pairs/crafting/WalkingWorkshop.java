package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.adaptation.crafting.PortableStations;
import art.arcane.adapt.content.golem.GolemAnchor;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.CraftingStation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Golemancy, third ability: sneak right-click one of your golems with an empty hand to open a station
 * kept in its home chest, wherever the golem has walked, with no Portable Tables hunger. A crafting table works from
 * level 1, stonecutters, looms and cartography tables from level 2, anvils and grindstones at level 3.
 */
public final class WalkingWorkshop extends PairAbility<WalkingWorkshop.Config> {
  private static final double REACH = 3D;
  private Subscription workshopKey = Subscription.NONE;

  public WalkingWorkshop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fletching_table"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, stations(level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    workshopKey = BindingRoute.on(this, CraftingDeclarations.BIND_WALKING_WORKSHOP, (PlayerRef p) -> pressed(p));
  }

  @Override
  public void unregister() {
    workshopKey.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    if (e.isCancelled() || e.protectionProbe() || e.hand() != Hand.MAIN_HAND
        || !BindingRoute.vanilla(e.player(), CraftingDeclarations.BIND_WALKING_WORKSHOP)) {
      return;
    }
    if (open(e.player(), e.clicked(), true)) {
      e.setCancelled(true);
    }
  }

  private void pressed(PlayerRef player) {
    Loc eye = player.eyeLocation();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), REACH, 0D,
        (EntityRef entity) -> GolemancyRuntime.handle(entity).isPresent());
    if (hit != null && hit.entity() != null && ProtectionProbes.attemptEntityInteract(player, hit.entity())) {
      open(player, hit.entity(), false);
    }
  }

  private boolean open(PlayerRef player, EntityRef clicked, boolean gesture) {
    ItemRef hand = player.inventory().mainHand();
    if ((gesture && !player.isSneaking()) || (hand != null && !hand.isEmpty()) || getActiveLevel(player) <= 0) {
      return false;
    }
    Optional<GolemHandle> golem = GolemancyRuntime.handle(clicked)
        .filter((GolemHandle handle) -> handle.owner().equals(player.uuid()) && !handle.isDormant());
    if (golem.isEmpty() || !Parents.learned(player, CraftingStations.ID)) {
      return false;
    }
    return fire(player, null, clicked.location(), false, golem.get());
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    InventoryRef chest = golem == null ? null : homeChest(golem);
    CraftingStation station = chest == null ? null : kept(chest, use.level());
    if (station == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    player.openStation(station);
    FidelityKit.layer(golem.entity(), CraftingDeclarations.LAYER_HELD_STATION, null, station.ordinal(), 200);
    fx(use.center(), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player)
        .sound(Sounds.BLOCK_ANVIL_STEP, 0.4F, 1.4F);
    return Outcome.INSTANT;
  }

  /** The first station in the chest that works at {@code level}, or null. */
  static @Nullable CraftingStation kept(InventoryRef chest, int level) {
    for (ItemRef item : chest.contents()) {
      CraftingStation station = item == null || item.isEmpty() ? null : PortableStations.station(item.type());
      if (station != null && opensAt(station) <= level) {
        return station;
      }
    }
    return null;
  }

  /** The lowest level that opens {@code station}. */
  static int opensAt(CraftingStation station) {
    return switch (station) {
      case WORKBENCH -> 1;
      case STONECUTTER, LOOM, CARTOGRAPHY -> 2;
      default -> 3;
    };
  }

  private static int stations(int level) {
    int count = 0;
    for (CraftingStation station : CraftingStation.values()) {
      count += opensAt(station) <= level ? 1 : 0;
    }
    return count;
  }

  private @Nullable InventoryRef homeChest(GolemHandle golem) {
    GolemAnchor anchor = golem.state().homeChest();
    MobRef body = golem.entity();
    WorldRef world = anchor == null || body == null ? null : AdaptApi.platform().host().world(anchor.world());
    if (world == null || !world.equals(body.world())) {
      return null;
    }
    double dx = body.location().x() - anchor.x();
    double dz = body.location().z() - anchor.z();
    double reach = getConfig().homeChestReach;
    if (dx * dx + dz * dz > reach * reach) {
      return null;
    }
    BlockRef block = world.blockAt(anchor.x(), anchor.y(), anchor.z());
    return block == null ? null : block.container();
  }

  @ConfigDescription("Sneak right-click your golem with an empty hand to open a station kept in its home chest.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest a golem can be from its home chest and still open its stations, in blocks.", impact = "Higher values let golems wander farther from home.")
    double homeChestReach = 96D;
  }
}
