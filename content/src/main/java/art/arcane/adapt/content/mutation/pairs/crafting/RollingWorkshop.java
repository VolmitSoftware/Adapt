package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.crafting.CraftingStations;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.RecentStep;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryCloseEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Kinetics, first ability: a Portable Table opened on the move remembers your speed, and closing it
 * hands that speed back.
 */
public final class RollingWorkshop extends PairAbility<RollingWorkshop.Config> {
  private static final KernelGrants PUSH = new KernelGrants(CraftingDeclarations.KERNEL_PUSH);
  private final Map<UUID, Vec3> carried = playerState();
  private final RecentStep steps = new RecentStep(playerState());

  public RollingWorkshop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("minecart"));
    requires(CraftingStations.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().keptByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      steps.record(e);
    }
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (CraftingStations.opensStation(e)) {
      opened(e.player());
    }
  }

  private void opened(PlayerRef player) {
    Vec3 stride = steps.step(player);
    if (PortableUse.opened(player)
        && stride.lengthSquared() > getConfig().minimumSpeed * getConfig().minimumSpeed
        && getActiveLevel(player) > 0) {
      carried.put(player.uuid(), stride);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    carried.remove(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryCloseEvent e) {
    PlayerRef player = e.player();
    Vec3 speed = carried.remove(player.uuid());
    if (speed != null) {
      fire(player, null, player.location(), false, speed);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Vec3 speed = context(Vec3.class);
    if (speed == null) {
      return Outcome.MISSED;
    }
    Vec3 kept = speed.multiply(byLevel(getConfig().keptByLevel, use.level()));
    if (!PUSH.push(use.player(), kept)) {
      use.player().setVelocity(kept);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Portable Table opened on the move gives back your speed when it closes.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your speed given back at levels 1, 2 and 3.", impact = "Higher values keep more momentum.")
    double[] keptByLevel = {0.6D, 0.8D, 1D};
    @ConfigDoc(value = "Least speed, in blocks per tick, that counts as moving.", impact = "Higher values ignore slow walking.")
    double minimumSpeed = 0.05D;
  }
}
