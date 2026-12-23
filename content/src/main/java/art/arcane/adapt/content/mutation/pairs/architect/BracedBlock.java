package art.arcane.adapt.content.mutation.pairs.architect;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.protection.ProtectionProbes;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.architect.ArchitectBlockMarks;
import art.arcane.adapt.content.adaptation.kinetics.KineticsWindburst;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.ArchitectDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.display.Brightness;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jetbrains.annotations.Nullable;

/**
 * Architect leading Kinetics, third ability: a landed mace smash braces the player-placed blocks around the impact, so
 * explosions cannot blow them out for a while. Only blocks the smasher placed this session also resist pistons, so
 * nobody can jam another player's machine with it.
 */
public final class BracedBlock extends PairAbility<BracedBlock.Config> {
  private static final int MAX_STRAPS = 32;
  private static final int LOUD = 3;
  private static final Id IRON = Id.minecraft("iron_block");
  private static final Id CHAIN_BREAK = Id.minecraft("block.chain.break");
  private static final Brightness LIT = new Brightness(12, 12);
  private final ArchitectBlockMarks braced = new ArchitectBlockMarks();
  private final ArchitectBlockMarks pistonLocked = new ArchitectBlockMarks();
  private final PlacedBlocks placed = new PlacedBlocks(512);
  private final BlockOverlays straps = new BlockOverlays(this, Id.adapt("architect/braced_block"),
      ArchitectDeclarations.Cues.STRAP_FADE, MAX_STRAPS);
  private final Map<BlockRef, DisplayRig> rigs = new ConcurrentHashMap<>();

  /** The blocks one smash braces. */
  private record Walls(List<BlockRef> blocks, List<LivingRef> monsters) {
  }

  public BracedBlock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().bracedMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || !KineticsWindburst.smashLands(e.originalResult(), e.result())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    Loc landing = player.location();
    int radius = (int) byLevel(getConfig().radiusByLevel, level);
    if (!AdaptApi.scheduler().ownsArea(landing, radius, radius)) {
      return;
    }
    List<BlockRef> walls = walls(player, landing, radius, byLevel(getConfig().blocksByLevel, level));
    List<LivingRef> targets = TargetRules.hostiles(this, player, landing, radius, byLevel(getConfig().maxLiftedByLevel, level));
    if (!walls.isEmpty() || !targets.isEmpty()) {
      fire(player, null, landing, false, new Walls(walls, targets));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (e.isCancelled()) {
      return;
    }
    // A braced block can leave without a break, by fire or a command, and the brace must not pass to the next one.
    unbrace(e.block());
    if (getActiveLevel(e.player()) > 0) {
      placed.record(e.player(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      unbrace(e.block());
    }
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  /** The player-placed blocks around the landing the smasher could break by hand, nearest first. */
  private static List<BlockRef> walls(PlayerRef player, Loc landing, int radius, int most) {
    BlockRef origin = landing.world().blockAt(landing.blockX(), landing.blockY(), landing.blockZ());
    List<BlockRef> found = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dy = -radius; dy <= radius; dy++) {
        for (int dz = -radius; dz <= radius; dz++) {
          BlockRef block = origin.relative(dx, dy, dz);
          if (!block.isAir() && !block.isLiquid() && XpProvenance.wasPlaced(block)) {
            found.add(block);
          }
        }
      }
    }
    found.sort(Comparator.comparingDouble((BlockRef block) -> block.center().distanceSquared(landing)));
    List<BlockRef> walls = new ArrayList<>();
    for (BlockRef block : found) {
      if (walls.size() >= most) {
        break;
      }
      if (ProtectionProbes.attemptBlockBreakProbe(player, block)) {
        walls.add(block);
      }
    }
    return walls;
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    braced.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    braced.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    for (BlockRef block : e.blocks()) {
      if (pistonLocked.contains(block)) {
        e.setCancelled(true);
        return;
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Walls walls = context(Walls.class);
    PlayerRef player = use.player();
    if (walls == null) {
      return Outcome.MISSED;
    }
    for (LivingRef mob : walls.monsters()) {
      BlockRef ground = mob.world().blockAt(mob.location()).relative(BlockFace.DOWN);
      if (!ground.isSolid()) {
        continue;
      }
      double lift = byLevel(getConfig().launchByLevel, use.level());
      Vec3 away = mob.location().position().subtract(player.location().position()).withY(0D);
      Momentum.drive(this, player, mob, away.lengthSquared() > 0D ? away : new Vec3(0D, 0D, 1D),
          getConfig().shove, XpProvenance.wasPlaced(ground) ? lift * getConfig().builtMultiplier : lift);
      fx(mob.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .particle(Particles.blockCrack(ground.state()), 9, 0D, 0.2D, 0D, 0.25D, 0.1D);
    }
    if (walls.blocks().isEmpty()) {
      return Outcome.INSTANT;
    }
    long until = System.currentTimeMillis() + byLevel(getConfig().bracedMillisByLevel, use.level());
    int ticks = (int) (byLevel(getConfig().bracedMillisByLevel, use.level()) / 50L);
    Loc landing = player.location();
    List<BlockRef> blocks = walls.blocks();
    FxArgs.Builder args = FxArgs.builder();
    List<Vec3> flicks = new ArrayList<>();
    int longest = 0;
    for (int i = 0; i < blocks.size(); i++) {
      BlockRef block = blocks.get(i);
      braced.add(block, until);
      if (placed.placedBy(block, player.uuid())) {
        pistonLocked.add(block, until);
      }
      int faces = ArchitectPlain.openFaces(block);
      int delay = delay(block, landing);
      longest = Math.max(longest, delay);
      if (i < ArchitectPlain.MAX_BRACED) {
        args.vector("b" + i, block.center().position()).integer("f" + i, faces).integer("d" + i, delay);
      }
      BlockFace toward = toward(faces, landing.position().subtract(block.center().position()));
      Vec3 face = toward == null ? Vec3.UP : ArchitectPlain.unit(toward);
      flicks.add(block.center().position().add(face.multiply(0.55D)).subtract(landing.position()));
      FxArgs strap = FxArgs.builder().integer("faces", faces).vector("from", landing.position()).build();
      int left = Math.max(1, ticks - delay);
      AdaptApi.scheduler().runAt(block.location(), () -> {
        if (braced.contains(block)) {
          straps.show(player, block, strap, left);
          AdaptApi.scheduler().runAt(block.location(), () -> straps.expire(block), left);
        }
      }, Math.max(1, delay));
      ironStraps(player, block, faces, ticks);
      BlockFace laid = (faces & 1) != 0 ? BlockFace.UP : toward;
      if (laid != null) {
        Vec3 normal = ArchitectPlain.unit(laid);
        ArchitectPlain.packCard(this, block.center().add(normal.multiply(0.52D)), player, PackLook.STRUT,
            SkillMaterial.ARCHITECT_MORTAR, 1D, ArchitectPlain.cardFacing(normal), ticks);
      }
    }
    cue(landing, new FxCue(ArchitectDeclarations.Cues.BRACE_SET, args.integer("ticks", longest + 6).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
          for (Vec3 at : flicks) {
            fallback.particle(Particles.CRIT, 3, at.x(), at.y(), at.z(), 0.1D, 0D);
          }
          fallback.sound(Sounds.BLOCK_CHAIN_PLACE, 0.6F, 0.8F);
        });
    BlockRef first = blocks.get(0);
    AdaptApi.scheduler().runAt(first.location(), () -> sfx(first.center(), CHAIN_BREAK, 0.3F, 1.2F, FxKind.AESTHETIC, player),
        ticks);
    return Outcome.INSTANT;
  }

  /** Takes the brace, its straps and its iron bands off {@code block}. */
  private void unbrace(BlockRef block) {
    braced.remove(block);
    pistonLocked.remove(block);
    straps.remove(block);
    DisplayRig rig = rigs.remove(block);
    if (rig != null) {
      rig.close();
    }
  }

  /** For viewers without cues: an iron band across up to three open faces of {@code block}, top first, for the brace. */
  private void ironStraps(PlayerRef player, BlockRef block, int faces, int ticks) {
    DisplayRig rig = DisplayRig.open(this, block.center(), 32D, ticks + 4, FxKind.AESTHETIC, player, DisplayRig::fallbackViewer);
    if (rig == null) {
      return;
    }
    int laid = 0;
    for (int bit = 0; bit < ArchitectPlain.FACES.length && laid < 3; bit++) {
      if ((faces & (1 << bit)) != 0) {
        rig.block(IRON, band(ArchitectPlain.FACES[bit]), LIT);
        laid++;
      }
    }
    rig.reveal();
    DisplayRig older = rigs.put(block, rig);
    if (older != null) {
      older.close();
    }
    rig.later(ticks, () -> rigs.remove(block, rig));
  }

  /** A band 1 long, 0.08 wide and 0.02 thick lying across {@code face}, from the block's centre. */
  static Transform band(BlockFace face) {
    Vec3 size = switch (face) {
      case UP, DOWN -> new Vec3(1D, 0.02D, 0.08D);
      case EAST, WEST -> new Vec3(0.02D, 0.08D, 1D);
      default -> new Vec3(1D, 0.08D, 0.02D);
    };
    Vec3 out = ArchitectPlain.unit(face).multiply(0.5D + 0.01D);
    Vec3 corner = out.subtract(size.multiply(0.5D));
    return new Transform(corner, Quat.IDENTITY, size, Quat.IDENTITY);
  }

  /** Ticks after the smash the strap on {@code block} clamps: one a block of distance. */
  static int delay(BlockRef block, Loc landing) {
    return (int) Math.round(block.center().position().distance(landing.position()));
  }

  /** The open face in {@code faces} pointing most along {@code toward}, or null. */
  private static @Nullable BlockFace toward(int faces, Vec3 toward) {
    BlockFace best = null;
    double most = Double.NEGATIVE_INFINITY;
    for (int bit = 0; bit < ArchitectPlain.FACES.length; bit++) {
      BlockFace face = ArchitectPlain.FACES[bit];
      double along = ArchitectPlain.unit(face).dot(toward);
      if ((faces & (1 << bit)) != 0 && along > most) {
        best = face;
        most = along;
      }
    }
    return best;
  }

  @ConfigDescription("Mace smashes throw nearby monsters into the air and reinforce your walls against explosions. Built floors launch monsters higher.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most monsters lifted by a landed smash.", impact = "Higher values lift more monsters.")
    int[] maxLiftedByLevel = {3, 5, 8};
    @ConfigDoc(value = "Upward force of a smash under nearby monsters.", impact = "Higher values throw monsters higher.")
    double[] launchByLevel = {0.6D, 0.75D, 0.9D};
    @ConfigDoc(value = "Launch multiplier on built floors.", impact = "Higher values reward defending structures.")
    double builtMultiplier = 1.5D;
    @ConfigDoc(value = "Horizontal force of a floor impact.", impact = "Higher values push monsters farther away.")
    double shove = 0.3D;
    @ConfigDoc(value = "Blocks braced by a smash at levels 1, 2 and 3, nearest first.", impact = "Higher values brace more of a wall.")
    int[] blocksByLevel = {4, 6, 8};
    @ConfigDoc(value = "How far from the smash placed blocks are braced at levels 1, 2 and 3, in blocks.", impact = "Higher values reach more of the wall around the impact.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "How long a braced block holds at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep blocks braced longer.")
    long[] bracedMillisByLevel = {20_000L, 30_000L, 40_000L};
  }
}
