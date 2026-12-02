package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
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
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Discovery leading Herbalism, third ability: a Cartographer Pulse with a sapling or seeds in your off hand points
 * your compass at the nearest biome where that plant grows wild. The search reads the loaded land around you.
 */
public final class NativeGround extends PairAbility<NativeGround.Config> {
  private Subscription pulseHook = Subscription.NONE;

  private static final Map<String, List<String>> HOMES = Map.ofEntries(
      Map.entry("oak_sapling", List.of("forest", "plains")), Map.entry("birch_sapling", List.of("birch")),
      Map.entry("spruce_sapling", List.of("taiga", "grove")), Map.entry("jungle_sapling", List.of("jungle")),
      Map.entry("acacia_sapling", List.of("savanna")), Map.entry("dark_oak_sapling", List.of("dark_forest")),
      Map.entry("cherry_sapling", List.of("cherry")), Map.entry("mangrove_propagule", List.of("mangrove")),
      Map.entry("wheat_seeds", List.of("plains")), Map.entry("melon_seeds", List.of("jungle")),
      Map.entry("pumpkin_seeds", List.of("plains", "taiga")), Map.entry("beetroot_seeds", List.of("plains")),
      Map.entry("cocoa_beans", List.of("jungle")), Map.entry("sweet_berries", List.of("taiga")),
      Map.entry("bamboo", List.of("bamboo")), Map.entry("cactus", List.of("desert", "badlands")),
      Map.entry("sugar_cane", List.of("river", "swamp", "beach")));
  private static final Id LINE_BLOCK = Id.minecraft("lime_stained_glass");
  private static final Rgb LINE = new Rgb(120, 230, 90);

  public NativeGround(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flower_pot"));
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
    List<String> homes = HOMES.get(player.inventory().offHand().type().path());
    if (homes != null && pulse != null && pulse.getActiveLevel(player) > 0) {
      fire(player, null, player.location(), false, new Homes(homes));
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
    Homes homes = context(Homes.class);
    PlayerRef player = use.player();
    Loc found = homes == null ? null : nearest(player.location(), homes.biomes(), reach(use.level()), getConfig().sampleStep);
    if (found == null) {
      return Outcome.MISSED;
    }
    player.setCompassTarget(found);
    Loc eye = player.eyeLocation();
    Vec3 direction = new Vec3(found.x() - eye.x(), 0D, found.z() - eye.z()).normalize();
    Loc start = eye.add(direction.multiply(0.65D));
    if (MarkViews.beam(getId().toString(), "home-beam", player, found, LINE, getConfig().lineTicks * 4)) {
      DiscoverySixthSense.pointTowards(this, player, "home", direction.x(), direction.z(), Math.sqrt(found.distanceSquared(eye)),
          getConfig().lineTicks);
    } else {
      MarkViews.line(getId().toString(), "home", player, start, start.add(direction.multiply(6D)),
          AdaptApi.platform().host().items().blockState(LINE_BLOCK), LINE, 0.08D, getConfig().lineTicks);
    }
    return Outcome.INSTANT;
  }

  /**
   * The nearest surface spot within {@code reach} whose biome name holds one of {@code homes}, read around growing
   * square rings every {@code step} blocks over chunks that are already loaded.
   */
  static @Nullable Loc nearest(Loc center, List<String> homes, int reach, int step) {
    WorldRef world = center.world();
    int stride = Math.max(4, step);
    Loc here = read(world, center.blockX(), center.blockZ(), homes);
    if (here != null) {
      return here;
    }
    for (int radius = stride; radius <= reach; radius += stride) {
      for (int offset = -radius; offset < radius; offset += stride) {
        Loc found = firstOf(world, homes, center.blockX() + offset, center.blockZ() - radius,
            center.blockX() + radius, center.blockZ() + offset, center.blockX() - offset, center.blockZ() + radius,
            center.blockX() - radius, center.blockZ() - offset);
        if (found != null) {
          return found;
        }
      }
    }
    return null;
  }

  private static @Nullable Loc firstOf(WorldRef world, List<String> homes, int... spots) {
    for (int index = 0; index + 1 < spots.length; index += 2) {
      Loc found = read(world, spots[index], spots[index + 1], homes);
      if (found != null) {
        return found;
      }
    }
    return null;
  }

  private static @Nullable Loc read(WorldRef world, int x, int z, List<String> homes) {
    if (!world.isChunkLoaded(x >> 4, z >> 4) || !AdaptApi.scheduler().owns(world, x >> 4, z >> 4)) {
      return null;
    }
    int y = world.highestBlockY(x, z);
    Id biome = world.blockAt(x, y, z).biome();
    return biome != null && matches(biome.path(), homes) ? new Loc(world, x + 0.5D, y + 1D, z + 0.5D) : null;
  }

  private static boolean matches(String biome, List<String> homes) {
    for (String home : homes) {
      if (biome.contains(home)) {
        return true;
      }
    }
    return false;
  }

  /** The biome names a plant grows wild in. */
  record Homes(List<String> biomes) {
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

  @ConfigDescription("A Cartographer Pulse with a sapling or seeds in your off hand points at the nearest biome where it grows wild.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Search reach at levels 1, 2 and 3, in blocks; only loaded land is read.", impact = "Higher values search farther.")
    int[] reachByLevel = {500, 1000, 1500};
    @ConfigDoc(value = "Blocks between the read spots, at least 4.", impact = "Lower values miss fewer small biomes but read more spots.")
    int sampleStep = 16;
    @ConfigDoc(value = "How long the direction line shows, in ticks.", impact = "Higher values keep the line up longer.")
    int lineTicks = 80;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 20_000L, 20_000L};
    }
  }
}
