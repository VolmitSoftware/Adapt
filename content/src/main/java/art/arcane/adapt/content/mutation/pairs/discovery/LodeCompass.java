package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryCartographerPulse;
import art.arcane.adapt.content.adaptation.discovery.DiscoverySixthSense;
import art.arcane.adapt.content.adaptation.discovery.MarkViews;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

/**
 * Discovery leading Pickaxe, second ability: a Cartographer Pulse with ore in your off hand points your compass at
 * the nearest vein of that ore instead of a structure.
 */
public final class LodeCompass extends PairAbility<LodeCompass.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final Id LINE_BLOCK = Id.minecraft("light_gray_stained_glass");
  private static final Rgb LINE_COLOR = new Rgb(210, 210, 220);

  public LodeCompass(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("raw_iron"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, reach(level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    if (PairFinds.pulseClick(e)) {
      pulsed(e.player());
    }
  }

  private void pulsed(PlayerRef player) {
    if (getActiveLevel(player) <= 0) {
      return;
    }
    DiscoveryCartographerPulse pulse = PairAbility.owned(DiscoveryCartographerPulse.ID, DiscoveryCartographerPulse.class);
    String family = OreFamilies.ofItem(player.inventory().offHand().type());
    if (family != null && pulse != null && pulse.getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, family);
    }
  }

  @Override
  protected void onRuntimeActivated() {
    pulseHook = DiscoveryCartographerPulse.PRESSES.after(this, this::pulsed);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    MarkViews.clearViewer(getId().toString(), e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    String family = context(String.class);
    PlayerRef player = use.player();
    BlockRef vein = family == null ? null : nearest(player.location(), family, reach(use.level()), getConfig().sampleStep);
    if (vein == null) {
      return Outcome.MISSED;
    }
    Loc target = vein.center();
    player.setCompassTarget(target);
    Loc eye = player.eyeLocation();
    Vec3 direction = target.position().subtract(eye.position()).normalize();
    Loc start = eye.add(direction.multiply(0.65D));
    double horizontal = Math.sqrt((direction.x() * direction.x()) + (direction.z() * direction.z()));
    if (MarkPort.current().renders(player) && horizontal > 0.0D) {
      DiscoverySixthSense.pointTowards(this, player, "vein", direction.x() / horizontal, direction.z() / horizontal,
          Math.sqrt(target.distanceSquared(eye)), getConfig().lineTicks);
    } else {
      MarkViews.line(getId().toString(), "vein", player, start, start.add(direction.multiply(6D)),
          AdaptApi.platform().host().items().blockState(LINE_BLOCK), LINE_COLOR, 0.08D, getConfig().lineTicks);
    }
    long distance = Math.round(Math.sqrt(vein.center().distanceSquared(player.location())));
    if (distance <= getConfig().outlineRange) {
      MarkPort.current().box(getId().toString(), "vein-block", player, vein.location(), new Vec3(1D, 1D, 1D),
          MarkStyle.outline(LINE_COLOR).seenThroughWalls(), getConfig().lineTicks);
    }
    HudStatus.ambient(player, this, TextFormat.WHITE + Format.capitalizeWords(vein.type().path().replace('_', ' ')) + " "
        + TextFormat.GRAY + distance);
    return Outcome.INSTANT;
  }

  /**
   * The nearest ore of {@code family} within {@code reach}, read on a lattice of {@code step} blocks so a vein is found
   * without reading every block.
   */
  static @Nullable BlockRef nearest(Loc center, String family, int reach, int step) {
    WorldRef world = center.world();
    int stride = Math.max(1, step);
    int reachSquared = reach * reach;
    BlockRef best = null;
    double bestSquared = Double.MAX_VALUE;
    for (int dx = -reach; dx <= reach; dx += stride) {
      for (int dz = -reach; dz <= reach; dz += stride) {
        int x = center.blockX() + dx;
        int z = center.blockZ() + dz;
        if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
          continue;
        }
        for (int dy = -reach; dy <= reach; dy += stride) {
          int y = center.blockY() + dy;
          double squared = (double) (dx * dx) + (dy * dy) + (dz * dz);
          if (squared > reachSquared || squared >= bestSquared || y < world.minHeight() || y >= world.maxHeight()) {
            continue;
          }
          BlockRef block = world.blockAt(x, y, z);
          if (OreFamilies.member(block.type(), family)) {
            best = block;
            bestSquared = squared;
          }
        }
      }
    }
    return best;
  }

  @Override
  public void unregister() {
    pulseHook.cancel();
    MarkViews.clearChannel(getId().toString());
    super.unregister();
  }

  int reach(int level) {
    return Math.max(1, byLevel(getConfig().reachByLevel, level));
  }

  @ConfigDescription("A Cartographer Pulse with ore in your off hand points your compass at the nearest vein of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Distance within which a client with the mod outlines the vein itself, in blocks.", impact = "Higher values outline veins from farther away.")
    double outlineRange = 24D;
    @ConfigDoc(value = "Vein search reach at levels 1, 2 and 3, in blocks.", impact = "Higher values find veins farther away but read more blocks.")
    int[] reachByLevel = {24, 32, 48};
    @ConfigDoc(value = "Blocks between the read positions; veins are wider than one block.", impact = "Lower values miss fewer small veins but read more blocks.")
    int sampleStep = 2;
    @ConfigDoc(value = "How long the direction line shows, in ticks.", impact = "Higher values keep the line up longer.")
    int lineTicks = 80;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
