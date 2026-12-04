package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.InventoryKind;
import art.arcane.adapt.platform.event.inventory.InventoryOpenEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Crafting, third ability: a brewing stand in your hand opens your own stand from afar, the way a
 * Portable Table opens a crafting grid. The platform cannot run a stand that is not placed, so the stand in your hand
 * reaches the last stand of yours you opened, within a range.
 */
public final class PocketStand extends PairAbility<PocketStand.Config> {
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private final Map<UUID, BlockRef> lastStand = new ConcurrentHashMap<>();

  public PocketStand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cauldron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryOpenEvent e) {
    BlockRef block = e.holderBlock();
    if (!e.isCancelled() && e.kind() == InventoryKind.BREWING && block != null && getActiveLevel(e.player()) > 0
        && e.player().uuid().equals(BlockOwners.owner(block).orElse(null))) {
      lastStand.put(e.player().uuid(), block);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || e.item() == null
        || !BREWING_STAND.equals(e.item().type()) || getActiveLevel(player) <= 0) {
      return;
    }
    if (!lastStand.containsKey(player.uuid())) {
      HudStatus.show(player, this, Text.key(PairMessages.signatureKey(getSlot()) + ".no_stand"));
      return;
    }
    if (fire(player, null, player.location(), false)) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    lastStand.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    BlockRef stand = lastStand.get(player.uuid());
    double reach = byLevel(getConfig().reachByLevel, use.level());
    if (stand == null || !BREWING_STAND.equals(stand.type()) || !stand.location().sameWorld(player.location())
        || stand.center().distance(player.location()) > reach
        || !player.uuid().equals(BlockOwners.owner(stand).orElse(null))) {
      return Outcome.MISSED;
    }
    if (player.openBlockInventory(stand) == null) {
      return Outcome.MISSED;
    }
    ScreenPort.current().hud(player, HudWidgets.MENU_HEADER, FxArgs.builder().id(HudWidgets.ICON_ID, BREWING_STAND)
        .number(HudWidgets.VALUE, stand.center().distance(player.location())).text(HudWidgets.KEY, "pocket_stand")
        .build());
    cue(stand.center(), FxCue.of(BrewingDeclarations.Cues.STAND_PREVIEW), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A brewing stand in hand opens the last stand of yours you used, from a distance.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Farthest your stand can be at levels 1, 2 and 3, in blocks.", impact = "Higher values reach stands farther away.")
    double[] reachByLevel = {32D, 64D, 128D};
  }
}
