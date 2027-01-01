package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkLine;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.item.ChalkWandItem.Mode;
import art.arcane.adapt.content.item.ChalkWandItem.Point;
import art.arcane.adapt.content.item.ChalkWandItem.WandData;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Nether leading Architect, second ability: a chalk fill run on a finished line guide with a pickaxe in the off hand
 * bores a tunnel along the guide through Nether stone. Each guide cell is the middle of the tunnel floor; the section
 * is laid across the local direction of travel, so the tunnel follows bends. Nothing drops, ores and debris stay
 * outlined, and blocks touching lava or water stay so the bore never floods itself.
 */
public final class Hellroad extends PairAbility<Hellroad.Config> {
  private static final Id ANCIENT_DEBRIS = Id.minecraft("ancient_debris");
  private static final Id CRUMBLE = Id.minecraft("block.netherrack.break");
  private static final int SLICE_TICKS = 10;
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private final Map<UUID, Run> bores = playerState();

  public Hellroad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("netherrack"));
    requires(ArchitectChalkLine.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lengthByLevel, level), 1);
    statLore(v, byLevel(getConfig().widthByLevel, level) + "x" + byLevel(getConfig().heightByLevel, level), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  /** Read before Wrecking Hand, which takes a sneak-right-click with a chalk wand and no block as an undo. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.NORMAL)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!NetherChalk.fillClick(e) || !ItemKinds.isPickaxe(player.inventory().offHand())) {
      return;
    }
    WandData wand = ChalkWandItem.read(player.inventory().mainHand());
    if (wand == null || (wand.mode() != Mode.LINE && wand.mode() != Mode.POLYLINE) || wand.plan().isEmpty()
        || getActiveLevel(player) <= 0 || !NetherChalk.masterBuilder(player)) {
      return;
    }
    e.setUseItem(UseResult.DENY);
    e.setUseBlock(UseResult.DENY);
    e.setCancelled(true);
    Run running = bores.get(player.uuid());
    if (running != null && running.job.live()) {
      return;
    }
    fire(player, null, player.location(), false, wand);
  }

  @Override
  public void unregister() {
    for (Run run : List.copyOf(bores.values())) {
      run.stop();
    }
    bores.clear();
    super.unregister();
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    WandData wand = context(WandData.class);
    ArchitectChalkLine chalk = ArchitectBuilds.find(ArchitectChalkLine.ID, ArchitectChalkLine.class);
    ItemRef tool = player.inventory().offHand();
    if (wand == null || chalk == null || !ItemKinds.isPickaxe(tool)) {
      return Outcome.MISSED;
    }
    List<Point> guide = chalk.guide(player, wand);
    if (guide.size() < 2) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<Point> path = guide.subList(0, Math.min(guide.size(), Math.max(1, byLevel(getConfig().lengthByLevel, level))));
    List<BlockRef> cells = section(player.world(), path, byLevel(getConfig().widthByLevel, level),
        byLevel(getConfig().heightByLevel, level));
    AtomicInteger marked = new AtomicInteger();
    NetherKit.BoreJob job = NetherKit.bore(this, player, cells, this::boreable, tool,
        getConfig().blocksPerDurability, (BlockRef skipped) -> skipped(player, skipped, marked));
    Run run = new Run(player, job, tool);
    bores.put(player.uuid(), run);
    run.task = AdaptApi.scheduler().repeatEntity(player, run::tick, 1L, 1L, run::stop);
    cracks(player, path);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    return Outcome.QUIET;
  }

  boolean boreable(BlockRef block) {
    return getConfig().boreable.contains(block.type().toString());
  }

  /** The tunnel cells, slice by slice along the path: the floor row across the travel, then each layer above it. */
  static List<BlockRef> section(WorldRef world, List<Point> path, int width, int height) {
    Set<Point> floor = new LinkedHashSet<>();
    List<BlockRef> cells = new ArrayList<>();
    for (int index = 0; index < path.size(); index++) {
      List<Point> window = path.subList(Math.max(0, index - 1), Math.min(path.size(), index + 2));
      for (Point cell : ArchitectChalkFill.widen(window, Math.max(1, width))) {
        if (floor.add(cell)) {
          for (int up = 0; up < Math.max(1, height); up++) {
            cells.add(world.blockAt(cell.x(), cell.y() + up, cell.z()));
          }
        }
      }
    }
    return cells;
  }

  /** Ores and debris the bore left glow gold; Nether stone left beside lava or water glows ember. */
  private void skipped(PlayerRef player, BlockRef block, AtomicInteger marked) {
    Rgb glow;
    if (ANCIENT_DEBRIS.equals(block.type()) || ItemKinds.isOre(block.state())) {
      glow = SkillMaterial.find(Id.adapt("discovery")).map(SkillMaterial::primary).orElse(SkillMaterial.NETHER_EMBER);
    } else if (boreable(block) && wet(block)) {
      glow = SkillMaterial.NETHER_EMBER;
    } else {
      return;
    }
    if (marked.incrementAndGet() > Math.max(0, getConfig().marksPerBore)) {
      return;
    }
    int ticks = Math.max(1, getConfig().markTicks);
    if (!ExcavationFidelity.outline(getId().toString(), block.x() + "," + block.y() + "," + block.z(), player,
        block.location(), glow, ticks)) {
      fx(block.center(), FxPriority.TRAIL, FxKind.FUNCTIONAL, player).only(player)
          .particle(Particles.dust(glow, 1.2F), 8, 0D, 0D, 0D, 0.45D, 0D);
    }
  }

  private static boolean wet(BlockRef block) {
    for (BlockFace side : SIDES) {
      if (block.relative(side).isLiquid()) {
        return true;
      }
    }
    return false;
  }

  /** Red-hot cracks run down the guide ahead of the bore, one every few cells. */
  private void cracks(PlayerRef player, List<Point> path) {
    WorldRef world = player.world();
    int step = Math.max(1, getConfig().crackSpacing);
    for (int index = 0; index < path.size(); index += step) {
      Point cell = path.get(index);
      Point next = path.get(Math.min(path.size() - 1, index + 1));
      Point last = path.get(Math.max(0, index - 1));
      Vec3 ahead = new Vec3(next.x() - last.x(), next.y() - last.y(), next.z() - last.z());
      int delay = index / step;
      cue(world.blockAt(cell.x(), cell.y(), cell.z()).center(), new FxCue(NetherDeclarations.Cues.HELLROAD,
              FxArgs.builder().flag("crack", true).vector("ahead", ahead).integer("delay", delay).build()),
          FxPriority.TRAIL, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.LAVA, 1, 0D, 0.1D, 0D, 0.2D, 0D));
    }
  }

  /** One running bore: wears the off-hand pickaxe it was started with and shows each slice crumbling. */
  private final class Run {
    private final PlayerRef player;
    private final NetherKit.BoreJob job;
    private final ItemRef tool;
    private int written;
    private int shown;
    private volatile TaskHandle task;

    private Run(PlayerRef player, NetherKit.BoreJob job, ItemRef tool) {
      this.player = player;
      this.job = job;
      this.tool = tool;
      this.written = tool.damage();
    }

    private void tick() {
      int worn = tool.damage();
      if (worn != written) {
        ItemRef off = player.inventory().offHand();
        int held = off.damage();
        // Bukkit hands out a new reference to the same stack on every read, so its wear tells whether it is this pickaxe.
        if (!off.type().equals(tool.type()) || (held != worn && held != written)) {
          job.cancel();
        } else {
          if (held != worn) {
            player.inventory().setOffHand(tool);
          }
          written = worn;
        }
      }
      List<BlockRef> cleared = job.cleared();
      if (cleared.size() > shown) {
        BlockRef slice = cleared.get(cleared.size() - 1);
        int count = cleared.size() - shown;
        shown = cleared.size();
        cue(slice.center(), new FxCue(NetherDeclarations.Cues.HELLROAD, FxArgs.builder().flag("crack", false)
                .integer("cleared", count).build()),
            FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
              fx.particle(Particles.WHITE_ASH, Math.min(12, count), 0D, 0D, 0D, 0.6D, 0.02D)
                  .particle(Particles.SOUL_FIRE_FLAME, 2, 0D, 0D, 0D, 0.4D, 0.02D)
                  .sound(CRUMBLE, 0.4F, 0.8F);
              NetherChalk.packGlow(Hellroad.this, slice.center(), player, PackLook.SOUL_FLAME,
                  SkillMaterial.NETHER_SOUL, 0.8D, SLICE_TICKS);
            });
      }
      if (!job.live()) {
        stop();
      }
    }

    private void stop() {
      job.cancel();
      bores.remove(player.uuid(), this);
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("A chalk fill on a line guide with a pickaxe in the off hand bores a tunnel through Nether stone along the guide.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Guide blocks one bore follows, at levels 1, 2 and 3.", impact = "Higher values bore longer tunnels.")
    int[] lengthByLevel = {32, 64, 96};
    @ConfigDoc(value = "Tunnel width in blocks, at levels 1, 2 and 3.", impact = "Higher values bore wider tunnels.")
    int[] widthByLevel = {3, 3, 3};
    @ConfigDoc(value = "Tunnel height in blocks, at levels 1, 2 and 3.", impact = "Higher values bore taller tunnels.")
    int[] heightByLevel = {3, 3, 4};
    @ConfigDoc(value = "Block ids the bore clears; placed blocks, ores, debris and containers always stay.", impact = "Adding blocks lets the bore cut through them.")
    List<String> boreable = new ArrayList<>(List.of("minecraft:netherrack", "minecraft:basalt",
        "minecraft:blackstone", "minecraft:soul_sand", "minecraft:soul_soil", "minecraft:crimson_nylium",
        "minecraft:warped_nylium", "minecraft:magma_block"));
    @ConfigDoc(value = "Blocks cleared per point of pickaxe durability.", impact = "Higher values wear the pickaxe slower.")
    int blocksPerDurability = 9;
    @ConfigDoc(value = "How long ores and blocks left beside lava stay outlined, in ticks.", impact = "Higher values keep them outlined longer.")
    int markTicks = 200;
    @ConfigDoc(value = "Most blocks one bore outlines.", impact = "Higher values outline more at some cost.")
    int marksPerBore = 48;
    @ConfigDoc(value = "Guide blocks between the cracks drawn ahead of the bore.", impact = "Lower values draw more cracks at some cost.")
    int crackSpacing = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{45000L, 35000L, 25000L};
    }
  }
}
