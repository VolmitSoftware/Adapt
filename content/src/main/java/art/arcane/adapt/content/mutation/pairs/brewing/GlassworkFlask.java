package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.brewing.BrewThrows;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.entity.PotionSplashEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.DyeColor;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Brewing leading Architect, second ability: a splash you brewed, thrown sneaking, raises a short-lived wall of stained
 * glass in the potion's colour across the line of the throw where it breaks. The wall fills only air, never a cell a
 * creature stands in, breaks to any hit with no drops and is cleared on its timer or the next chunk load.
 */
public final class GlassworkFlask extends PairAbility<GlassworkFlask.Config> {
  private static final List<Id> GLASS = stainedGlass();
  private static final Id GLASS_PLACE = Id.minecraft("block.glass.place");
  private static final Id GLASS_BREAK = Id.minecraft("block.glass.break");
  private static final Id CHIME = Id.minecraft("block.amethyst_block.chime");
  /** How far outside the wall a creature's feet may stand and its body still reach into a cell. */
  private static final double BODY_REACH = 2D;
  private final ArchitectTemporaryBlocks walls = new ArchitectTemporaryBlocks(this, "brewing-glasswork-flask", GLASS,
      (BlockRef block) -> {
      }).breakable(true);

  public GlassworkFlask(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("light_blue_stained_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    walls.recoverLoadedChunks();
  }

  @Override
  public void unregister() {
    walls.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level) + "x" + byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PotionSplashEvent e) {
    BrewThrows.Throw thrown = e.isCancelled() ? null : BrewThrows.at(e.potion());
    if (thrown == null || !thrown.sneaking() || getActiveLevel(thrown.thrower()) <= 0) {
      return;
    }
    fire(thrown.thrower(), null, e.potion().location(), false, new Throw(e, thrown));
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    walls.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    walls.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    walls.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    walls.on(e);
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw context = context(Throw.class);
    if (context == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc at = context.splash().potion().location();
    WorldRef world = at.world();
    int width = byLevel(getConfig().widthByLevel, use.level());
    int height = byLevel(getConfig().heightByLevel, use.level());
    int ticks = (int) Math.max(1L, byLevel(getConfig().lifeMillisByLevel, use.level()) / 50L);
    Rgb color = BrewFx.color(context.splash().effects());
    Id glass = glassFor(color);
    double dx = at.x() - context.thrown().from().x();
    double dz = at.z() - context.thrown().from().z();
    boolean alongX = Math.abs(dz) >= Math.abs(dx);
    BlockRef base = ground(world.blockAt(at), height);
    List<BlockRef> cells = wall(base, width, height, alongX);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    List<Box> bodies = bodies(world, cells);
    List<BlockRef> raised = new ArrayList<>();
    for (BlockRef cell : cells) {
      if (cell.isAir() && !occupied(cell, bodies) && walls.raise(player, cell, ticks, glass)) {
        raised.add(cell);
      }
    }
    if (raised.isEmpty()) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc center = base.location().add(0.5D, 0D, 0.5D);
    FxArgs args = FxArgs.builder().color("color", color).id("block", glass).integer("width", width).integer("height", height)
        .flag("along_x", alongX).build();
    cue(center, new FxCue(BrewingDeclarations.Cues.GLASSWORK_FLASK, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1F), Math.min(getConfig().fallbackDust, raised.size()), 0D, height * 0.5D, 0D,
                width * 0.4D, 0D)
            .chord(GLASS_PLACE, 0.8F, 1.0F, CHIME, 0.6F, 1.2F));
    AdaptApi.scheduler().runAt(center, () -> shatter(center, glass, color, width, height), ticks);
    return Outcome.QUIET;
  }

  private void shatter(Loc center, Id glass, Rgb color, int width, int height) {
    cue(center, new FxCue(BrewingDeclarations.Cues.GLASSWORK_FLASK, FxArgs.builder().color("color", color).id("block", glass)
            .integer("width", width).integer("height", height).flag("shatter", true).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, null, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(color, 1F), getConfig().fallbackDust, 0D, height * 0.5D, 0D, width * 0.4D, 0D)
            .sound(GLASS_BREAK, 0.8F, 1.0F));
  }

  /** The first open cell above the ground under the impact, looking down at most {@code height} cells. */
  private static BlockRef ground(BlockRef impact, int height) {
    BlockRef cell = impact;
    for (int step = 0; step < height && cell.y() > cell.world().minHeight() && cell.relative(0, -1, 0).isAir(); step++) {
      cell = cell.relative(0, -1, 0);
    }
    return cell;
  }

  /** The wall's cells, the bottom row first, centred on {@code base} and running across the throw. */
  static List<BlockRef> wall(BlockRef base, int width, int height, boolean alongX) {
    List<BlockRef> cells = new ArrayList<>(width * height);
    int left = -(width - 1) / 2;
    int top = Math.min(height, base.world().maxHeight() - base.y());
    for (int row = 0; row < top; row++) {
      for (int column = left; column < left + width; column++) {
        cells.add(alongX ? base.relative(column, row, 0) : base.relative(0, row, column));
      }
    }
    return cells;
  }

  /** The bodies of living creatures near the wall. */
  private static List<Box> bodies(WorldRef world, List<BlockRef> cells) {
    BlockRef first = cells.get(0);
    BlockRef last = cells.get(cells.size() - 1);
    Box around = new Box(Math.min(first.x(), last.x()), first.y(), Math.min(first.z(), last.z()),
        Math.max(first.x(), last.x()) + 1D, last.y() + 1D, Math.max(first.z(), last.z()) + 1D).expand(BODY_REACH);
    List<Box> bodies = new ArrayList<>();
    for (EntityRef entity : world.entitiesIn(around, (EntityRef entity) -> entity instanceof LivingRef && entity.isValid())) {
      bodies.add(entity.boundingBox());
    }
    return bodies;
  }

  private static boolean occupied(BlockRef cell, List<Box> bodies) {
    Box space = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
    for (Box body : bodies) {
      if (body.overlaps(space)) {
        return true;
      }
    }
    return false;
  }

  /** The stained glass whose dye is nearest {@code color}. */
  static Id glassFor(Rgb color) {
    DyeColor best = DyeColor.WHITE;
    double bestDistance = Double.MAX_VALUE;
    for (DyeColor dye : DyeColor.values()) {
      Rgb tone = dye.color();
      double r = tone.red() - color.red();
      double g = tone.green() - color.green();
      double b = tone.blue() - color.blue();
      double distance = r * r + g * g + b * b;
      if (distance < bestDistance) {
        best = dye;
        bestDistance = distance;
      }
    }
    return Id.minecraft(best.id() + "_stained_glass");
  }

  private static List<Id> stainedGlass() {
    List<Id> glass = new ArrayList<>();
    for (DyeColor dye : DyeColor.values()) {
      glass.add(Id.minecraft(dye.id() + "_stained_glass"));
    }
    return List.copyOf(glass);
  }

  private record Throw(PotionSplashEvent splash, BrewThrows.Throw thrown) {
  }

  @ConfigDescription("A splash you brewed, thrown sneaking, raises a short-lived wall of stained glass in the potion's colour where it breaks.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks at levels 1, 2 and 3.", impact = "Higher values cover wider lanes.")
    int[] widthByLevel = {5, 7, 9};
    @ConfigDoc(value = "Wall height in blocks at levels 1, 2 and 3.", impact = "Higher values block higher shots and leaps.")
    int[] heightByLevel = {3, 4, 5};
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the cover up longer.")
    long[] lifeMillisByLevel = {8_000L, 12_000L, 16_000L};
    @ConfigDoc(value = "Most coloured dust particles a plain client sees as the wall rises or shatters.", impact = "Higher values show a thicker burst without the Adapt client.")
    int fallbackDust = 24;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 12_000L};
    }
  }
}
