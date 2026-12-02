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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stealth leading Nether, second ability: while you sneak, Item Snatch pulls drops out of lava and fire before they
 * burn, from farther away than it reaches on dry ground.
 */
public final class LavaSnatch extends PairAbility<LavaSnatch.Config> {
  private static final Set<String> BURNING = Set.of("lava", "fire", "soul_fire");

  private final Map<UUID, Long> nextPulse = new ConcurrentHashMap<>();

  public LavaSnatch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lava_bucket"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().reachByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSneaking()) {
      return;
    }
    long now = System.currentTimeMillis();
    Long next = nextPulse.get(player.uuid());
    if ((next != null && now < next) || getActiveLevel(player) <= 0) {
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
    int pulled = 0;
    for (ItemEntityRef drop : StealthKit.drops(player, byLevel(getConfig().reachByLevel, use.level()),
        getConfig().maxItems, (ItemEntityRef item) -> burning(item) && canSnatchItem(player, item))) {
      drop.setFireTicks(0);
      UnarmedFx.flyIn(drop.item(), drop.location(), player);
      if (safeGiveItem(player, drop, drop.item().copy())) {
        pulled++;
      }
    }
    if (pulled == 0) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), new FxCue(StealthDeclarations.cue("lava_cool"), FxArgs.builder()
            .vector("direction", player.eyeLocation().direction()).integer("count", pulled).build()), FxPriority.TRAIL,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.SMALL_FLAME, 6, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean burning(ItemEntityRef item) {
    if (item.isInLava() || item.fireTicks() > 0) {
      return true;
    }
    BlockRef in = item.world().blockAt(item.location());
    Id type = in.type();
    return type != null && type.isMinecraft() && BURNING.contains(type.path());
  }

  @Override
  public void unregister() {
    nextPulse.clear();
    super.unregister();
  }

  @ConfigDescription("While you sneak, Item Snatch pulls drops out of lava and fire before they burn.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Reach in blocks over lava and fire at levels 1, 2 and 3.", impact = "Higher values save drops from farther away.")
    double[] reachByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Most drops saved on each pulse.", impact = "Bounds the work per pulse.")
    int maxItems = 16;
    @ConfigDoc(value = "Time between two pulls while you sneak, in milliseconds.", impact = "Lower values save drops sooner but scan more.")
    long pulseMillis = 150L;
  }
}
