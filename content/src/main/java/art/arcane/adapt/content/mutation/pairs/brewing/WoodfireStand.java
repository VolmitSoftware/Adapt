package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.adaptation.brewing.BrewingSuperHeated;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.inventory.InventoryClickEvent;
import art.arcane.adapt.platform.event.inventory.InventoryMoveItemEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BrewingStandRef;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Axes, second ability: your stands count a lit campfire under them as Super Heated Brew's fire, and
 * logs fed to a stand with a right-click speed up its current brew.
 */
public final class WoodfireStand extends PairAbility<WoodfireStand.Config> {
  private static final Id BREWING_STAND = Id.minecraft("brewing_stand");
  private static final Id CAMPFIRE = Id.minecraft("campfire");
  private static final int ROUND_TICKS = 20;
  private final StandWarp warp = new StandWarp();
  private final Map<BlockRef, Integer> logs = new ConcurrentHashMap<>();

  public WoodfireStand(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("campfire"));
    setInterval(ROUND_TICKS * 50L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().perLogByLevel, level), 0), 1);
    statLore(v, Format.f(getConfig().maxLogs), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryClickEvent e) {
    warp.watch(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(InventoryMoveItemEvent e) {
    warp.watch(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BrewEvent e) {
    logs.remove(e.block());
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    BlockRef block = e.clickedBlock();
    if (e.action() != InteractAction.RIGHT_CLICK_BLOCK || e.hand() != Hand.MAIN_HAND || block == null
        || !BREWING_STAND.equals(block.type()) || e.item() == null || !ItemKinds.isLog(e.item())
        || getActiveLevel(player) <= 0 || !player.uuid().equals(BlockOwners.owner(block).orElse(null))) {
      return;
    }
    if (fire(player, null, block.center(), false, block)) {
      e.setCancelled(true);
    }
  }

  @Override
  public boolean hasTickDemand() {
    return !warp.idle();
  }

  @Override
  public void onTick() {
    warp.tick(ROUND_TICKS, this::ownerEffectLevel, (BrewingStandRef stand, UUID owner, int level) ->
        campfireBoost(stand.block(), owner) + (logs.getOrDefault(stand.block(), 0) * byLevel(getConfig().perLogByLevel, level)));
  }

  @Override
  public Outcome run(BlockUse use) {
    BlockRef block = context(BlockRef.class);
    PlayerRef player = use.player();
    ItemRef held = player.inventory().mainHand();
    int fed = block == null ? getConfig().maxLogs : logs.getOrDefault(block, 0);
    if (block == null || fed >= getConfig().maxLogs || !ItemKinds.isLog(held)
        || block.brewingStand().map(BrewingStandRef::brewingTime).orElse(0) <= 0) {
      return Outcome.MISSED;
    }
    logs.put(block, fed + 1);
    Brews.fly(held, player.location().add(0D, 1D, 0D), use.center().add(0D, -0.8D, 0D));
    held.setAmount(held.amount() - 1);
    player.inventory().setMainHand(held);
    warp.watch(block);
    cue(use.center(), FxCue.of(BrewingDeclarations.Cues.CAMPFIRE_CLIMB), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
        .particle(Particles.FLAME, 6, 0.2D, 0.2D, 0.2D, 0.02D, 0D));
    return Outcome.INSTANT;
  }

  private double campfireBoost(BlockRef stand, UUID owner) {
    BlockRef below = stand.relative(BlockFace.DOWN);
    if (!CAMPFIRE.equals(below.type()) || "false".equals(below.state().property("lit"))) {
      return 0D;
    }
    BrewingSuperHeated heated = PairAbility.owned(BrewingSuperHeated.ID, BrewingSuperHeated.class);
    if (heated == null || !heated.isEnabled()) {
      return getConfig().fallbackCampfireBoost;
    }
    int level = Math.max(1, heated.ownerEffectLevel(owner));
    return heated.getFireBoost(heated.getLevelPercent(level));
  }

  @ConfigDescription("Campfires under your stands heat them, and logs fed to a stand speed its brew.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster each log makes the current brew, at levels 1, 2 and 3.", impact = "Higher values finish fed brews sooner.")
    double[] perLogByLevel = {0.04D, 0.06D, 0.08D};
    @ConfigDoc(value = "Most logs one brew takes.", impact = "Higher values allow faster fed brews.")
    int maxLogs = 8;
    @ConfigDoc(value = "Campfire speed-up when Super Heated Brew is disabled.", impact = "Higher values heat stands more.")
    double fallbackCampfireBoost = 0.2D;
  }
}
