package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.api.fx.SpeciesSounds;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.adaptation.architect.ArchitectTemporaryBlocks;
import art.arcane.adapt.content.adaptation.architect.upgraded.Skyhook;
import art.arcane.adapt.content.adaptation.taming.TameBonds;
import art.arcane.adapt.content.adaptation.taming.upgraded.Alpha;
import art.arcane.adapt.content.mutation.pairs.MountPace;
import art.arcane.adapt.content.mutation.pairs.MutationStore;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockExplodeEvent;
import art.arcane.adapt.platform.event.block.BlockPistonEvent;
import art.arcane.adapt.platform.event.entity.EntityExplodeEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.event.world.ChunkEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Taming leading Architect, first ability: with Road mode on, the bonded mount lays Skyhook's temporary tinted glass
 * under its hooves over air, water and lava, and ramps upward while the rider looks up, up to a height over the ground.
 */
public final class HoofedRoad extends PairAbility<HoofedRoad.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final Id WATER = Id.minecraft("water");
  private static final Id LAVA = Id.minecraft("lava");
  private static final String SOURCE_LEVEL = "0";

  private final MutationStore.PlayerSlot<Boolean> roadMode = MutationStore.player(this, "road", DataCodecs.BOOLEAN, 8);
  private final Map<UUID, Trail> trails = playerState();
  private final MountPace pace = new MountPace(playerState());
  private final ArchitectTemporaryBlocks glass = new ArchitectTemporaryBlocks(this, "taming-hoofed-road",
      List.of(TINTED_GLASS), this::faded).breakable(true);
  private final TemporaryTerrain fluidRoad = new TemporaryTerrain(this, "taming-hoofed-road-fluid");

  public HoofedRoad(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
    requires(Skyhook.ID, Alpha.ID);
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().widthByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().budgetByLevel, level), 0), 3);
    statLore(v, Format.f(byLevel(getConfig().maxHeightByLevel, level), 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    glass.recoverLoadedChunks();
    fluidRoad.start();
  }

  @Override
  public void unregister() {
    trails.clear();
    glass.clear();
    fluidRoad.stop();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockPistonEvent e) {
    glass.on(e);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      glass.on(e);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(BlockExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityExplodeEvent e) {
    glass.spare(e.blocks());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEvent e) {
    glass.on(e);
  }

  /** Swap hands on the bonded mount turns Road mode on or off; the swap itself never happens while riding it. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || getActiveLevel(player) <= 0 || !(player.vehicle() instanceof LivingRef mount)
        || !TameBonds.bondedTo(player, mount)) {
      return;
    }
    e.setCancelled(true);
    boolean on = !roadOn(player);
    roadMode.set(player, on ? Boolean.TRUE : null);
    HudStatus.toggle(player.uuid(), this, on);
    HudStatus.show(player, (on ? TextFormat.GREEN : TextFormat.GRAY)
        + Text.key(getLocalizationKey() + (on ? ".road_on" : ".road_off")).resolve(player));
    Id saddle = SpeciesSounds.of(mount.type(), SpeciesSounds.Voice.SADDLE).orElse(Sounds.BLOCK_TRIPWIRE_ATTACH);
    cue(mount.location(), new FxCue(TamingDeclarations.CUE_HOOFED_ROAD, FxArgs.builder().text("kind", "toggle")
            .flag("on", on).id("species", mount.type()).build()),
        FxPriority.GAMEPLAY, FxKind.FUNCTIONAL, player,
        (FxEmitter fallback) -> fallback.sound(saddle, 0.5F, on ? 1.2F : 0.9F));
  }

  boolean roadOn(PlayerRef player) {
    return Boolean.TRUE.equals(roadMode.get(player));
  }

  /** Blocks of road the player may still lay before the mount has to stand on real ground again. */
  double budget(PlayerRef player) {
    Trail trail = trails.get(player.uuid());
    return trail == null ? byLevel(getConfig().budgetByLevel, getActiveLevel(player)) : trail.budget;
  }

  @Override
  public void onTick() {
    for (PlayerProfile data : learnedCandidates(AdaptApi.clock().millis())) {
      PlayerRef player = data.player();
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> ride(player));
      }
    }
  }

  private void ride(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !(player.vehicle() instanceof LivingRef mount) || !TameBonds.bondedTo(player, mount)) {
      return;
    }
    pace.sample(player);
    long now = AdaptApi.clock().millis();
    double max = byLevel(getConfig().budgetByLevel, level);
    Trail trail = trails.computeIfAbsent(player.uuid(), (UUID id) -> new Trail(max, now, mount.location()));
    if (mount.isOnGround() && !onRoad(mount)) {
      trail.budget = Math.min(max, trail.budget + (getConfig().refillPerSecond * (now - trail.at) / 1000D));
    }
    trail.at = now;
    Loc here = mount.location();
    if (here.sameWorld(trail.last)) {
      trail.travelled += Math.hypot(here.x() - trail.last.x(), here.z() - trail.last.z());
    }
    trail.last = here;
    if (roadOn(player)) {
      fire(player, mount, here, false, trail);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef mount = use.target();
    Trail trail = context(Trail.class);
    float pitch = player.location().pitch();
    if (mount == null || trail == null || pitch > getConfig().climbPitch) {
      return Outcome.MISSED;
    }
    Vec3 flat = pace.velocity(player, mount).withY(0D);
    if (flat.length() < getConfig().minSpeed) {
      return Outcome.MISSED;
    }
    Vec3 heading = flat.normalize();
    Loc at = mount.location();
    int floor = (int) Math.floor(at.y() - 0.01D);
    boolean climb = pitch < -getConfig().climbPitch && trail.travelled >= getConfig().raiseEveryBlocks;
    Loc ahead = at.add(heading.multiply(getConfig().lookahead + flat.length()));
    List<BlockRef> cells = new ArrayList<>(row(at, floor, heading, use.level()));
    cells.addAll(row(ahead, climb ? floor + 1 : floor, heading, use.level()));
    int life = byLevel(getConfig().lifeTicksByLevel, use.level());
    int maxHeight = byLevel(getConfig().maxHeightByLevel, use.level());
    int laid = 0;
    boolean raised = false;
    for (BlockRef cell : cells) {
      if (laid >= getConfig().blocksPerTick || trail.budget < 1D) {
        break;
      }
      if (open(cell) && grounded(cell, maxHeight) && lay(player, cell, life)) {
        laid++;
        trail.budget -= 1D;
        raised |= cell.y() > floor;
      }
    }
    if (laid == 0) {
      return Outcome.MISSED;
    }
    if (raised) {
      trail.travelled = 0D;
    }
    BlockRef front = cells.get(cells.size() - 1);
    cue(front.location().add(0.5D, 1D, 0.5D), new FxCue(TamingDeclarations.CUE_HOOFED_ROAD, FxArgs.builder()
            .text("kind", "lay").vector("direction", heading).integer("width", byLevel(getConfig().widthByLevel, use.level()))
            .flag("climb", raised).build()),
        FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.particle(Particles.WAX_ON, 3, 0D, 0.05D, 0D, 0.4D, 0D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.3F, 1.3F));
    return Outcome.QUIET;
  }

  /** The cells of one road row at {@code y} across the heading, centre first. */
  private List<BlockRef> row(Loc at, int y, Vec3 heading, int level) {
    int width = byLevel(getConfig().widthByLevel, level);
    Vec3 across = new Vec3(-heading.z(), 0D, heading.x());
    List<BlockRef> cells = new ArrayList<>(width);
    for (int index = 0; index < width; index++) {
      int offset = index == 0 ? 0 : (index % 2 == 1 ? 1 : -1) * ((index + 1) / 2);
      Loc spot = at.add(across.multiply(offset));
      BlockRef cell = at.world().blockAt((int) Math.floor(spot.x()), y, (int) Math.floor(spot.z()));
      if (!cells.contains(cell)) {
        cells.add(cell);
      }
    }
    return cells;
  }

  /** Air, or a water or lava source the road may stand in. */
  private static boolean open(BlockRef cell) {
    if (cell.isAir()) {
      return true;
    }
    Id type = cell.type();
    if (!WATER.equals(type) && !LAVA.equals(type)) {
      return false;
    }
    String level = cell.state().property("level");
    return level == null || SOURCE_LEVEL.equals(level);
  }

  /** Whether real ground, or the surface of a fluid, lies no more than {@code maxHeight} blocks under the cell. */
  private boolean grounded(BlockRef cell, int maxHeight) {
    for (int drop = 1; drop <= maxHeight; drop++) {
      BlockRef below = cell.relative(0, -drop, 0);
      if (below.y() < below.world().minHeight()) {
        return false;
      }
      if ((below.isSolid() || below.isLiquid()) && !road(below)) {
        return true;
      }
    }
    return false;
  }

  private boolean lay(PlayerRef player, BlockRef cell, int life) {
    if (cell.isAir()) {
      return glass.raise(player, cell, life, TINTED_GLASS);
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    return fluidRoad.place(player, List.of(new TemporaryTerrain.BlockChange(cell, state)), life,
        new TemporaryTerrain.Rules(false, true, 0, false, false, null)) != null;
  }

  private boolean road(BlockRef block) {
    return glass.contains(block) || fluidRoad.owns(block);
  }

  private boolean onRoad(LivingRef mount) {
    Loc at = mount.location();
    return road(at.world().blockAt(at.blockX(), (int) Math.floor(at.y() - 0.01D), at.blockZ()));
  }

  private void faded(BlockRef block) {
    cue(block.location().add(0.5D, 0.5D, 0.5D), new FxCue(TamingDeclarations.CUE_HOOFED_ROAD,
            FxArgs.builder().text("kind", "fade").build()),
        FxPriority.AMBIENT, FxKind.AESTHETIC, null,
        (FxEmitter fallback) -> fallback.particle(Particles.GLOW, 2, 0D, 0D, 0D, 0.3D, 0D));
  }

  /** What one rider's road has left: the block budget, and how far the mount went since the road last rose. */
  private static final class Trail {
    private double budget;
    private long at;
    private Loc last;
    private double travelled;

    private Trail(double budget, long at, Loc last) {
      this.budget = budget;
      this.at = at;
      this.last = last;
    }
  }

  @ConfigDescription("Your bonded mount lays temporary glass under its hooves over gaps, water and lava, and ramps up when you look up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the road in blocks, at levels 1, 2 and 3.", impact = "Higher values lay a wider road.")
    int[] widthByLevel = {1, 2, 3};
    @ConfigDoc(value = "Ticks each road block stands before it goes away, at levels 1, 2 and 3.", impact = "Higher values leave the road longer.")
    int[] lifeTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Road blocks that can be laid before the mount must stand on real ground again, at levels 1, 2 and 3.", impact = "Higher values cross wider gaps.")
    int[] budgetByLevel = {64, 128, 256};
    @ConfigDoc(value = "Road blocks the budget regains each second while the mount stands on real ground.", impact = "Higher values refill the road faster.")
    double refillPerSecond = 8D;
    @ConfigDoc(value = "Degrees above or below level the rider must look to ramp the road up, or to lay nothing.", impact = "Lower values ramp and stop the road with a smaller head tilt.")
    float climbPitch = 30F;
    @ConfigDoc(value = "Highest the road may stand above the ground beneath it, in blocks, at levels 1, 2 and 3.", impact = "Higher values let the road climb higher.")
    int[] maxHeightByLevel = {8, 12, 16};
    @ConfigDoc(value = "Blocks the mount must travel between two one-block rises of the road.", impact = "Lower values make a steeper ramp.")
    double raiseEveryBlocks = 2D;
    @ConfigDoc(value = "How far ahead of the mount the next road row is laid, in blocks, before its speed is added.", impact = "Higher values lay the road earlier.")
    double lookahead = 1D;
    @ConfigDoc(value = "Most road blocks laid in one tick.", impact = "Higher values keep up with faster mounts at some cost.")
    int blocksPerTick = 3;
    @ConfigDoc(value = "Slowest the mount may move and still lay road, in blocks per tick.", impact = "Lower values lay road for a mount that barely moves.")
    double minSpeed = 0.02D;
  }
}
