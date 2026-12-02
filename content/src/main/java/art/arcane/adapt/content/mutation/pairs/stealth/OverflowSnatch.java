package art.arcane.adapt.content.mutation.pairs.stealth;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.golem.GolemCoreType;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Golemancy, second ability: when your inventory is full, Item Snatch sends what it grabs to your
 * nearest Gatherer golem instead, and the golem takes it home.
 */
public final class OverflowSnatch extends PairAbility<OverflowSnatch.Config> {
  private static final int STORAGE_SLOTS = 36;
  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public OverflowSnatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hopper"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().golemRadiusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0 || !full(player)) {
      return;
    }
    nextPulse.put(player.uuid(), now + getConfig().pulseMillis);
    fire(player, null, player.location(), false);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    nextPulse.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    GolemHandle gatherer = OwnedGolems.nearest(player, player.location(), byLevel(getConfig().golemRadiusByLevel, use.level()),
        (GolemHandle handle) -> handle.core() == GolemCoreType.GATHERER);
    MobRef golem = gatherer == null ? null : gatherer.entity();
    if (golem == null) {
      return Outcome.MISSED;
    }
    int sent = 0;
    for (ItemEntityRef drop : StealthKit.drops(player, getConfig().snatchReach, getConfig().maxItems,
        (ItemEntityRef item) -> canSnatchItem(player, item))) {
      UnarmedFx.flyIn(drop.item(), drop.location(), golem);
      drop.teleport(golem.location().add(0, 0.5D, 0), TeleportCause.PLUGIN);
      sent++;
    }
    if (sent == 0) {
      return Outcome.MISSED;
    }
    cue(golem.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("golem_stow"), FxArgs.builder()
            .integer("count", sent).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.burst(Particles.PORTAL, 8, 0.4D));
    return Outcome.INSTANT;
  }

  /** Whether every storage slot is taken; armor, off hand and Paper's body and saddle slots never take a pickup. */
  private static boolean full(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < Math.min(STORAGE_SLOTS, inventory.size()); slot++) {
      ItemRef item = inventory.item(slot);
      if (item == null || item.isEmpty()) {
        return false;
      }
    }
    return true;
  }

  @Override
  public void unregister() {
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("With a full inventory, Item Snatch sends its grabs to your nearest Gatherer golem.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks of the Gatherer golem the drops go to at levels 1, 2 and 3.", impact = "Higher values reach golems farther away.")
    double[] golemRadiusByLevel = {8D, 16D, 32D};
    @ConfigDoc(value = "Item Snatch's reach for the drops, in blocks.", impact = "Higher values send drops from farther away.")
    double snatchReach = 3D;
    @ConfigDoc(value = "Most drops sent on each pulse.", impact = "Bounds the work per pulse.")
    int maxItems = 16;
    @ConfigDoc(value = "Time between two sends while you sneak, in milliseconds.", impact = "Lower values send sooner but scan more.")
    long pulseMillis = 250L;
  }
}
