package art.arcane.adapt.content.mutation.pairs.stealth;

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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectChalkFill;
import art.arcane.adapt.content.item.ChalkWandItem;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Stealth leading Architect, first ability. A Smoke Pellet raises a full ring of temporary tinted glass one block
 * outside its cloud, boxing in the creatures the smoke blinds. The ring climbs in a spiral, row by row.
 */
public final class SmokeCage extends SmokeAbility<SmokeCage.Config> {
  static final Id CUE = StealthDeclarations.cue("smoke_cage");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "stealth-smoke-cage");
  private final Map<UUID, List<TemporaryTerrain.Lease>> cages = playerState();

  public SmokeCage(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    terrain.start();
  }

  @Override
  public void unregister() {
    cages.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().heightByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Override
  public Outcome run(BlockUse use) {
    SmokeThrow.Cloud cloud = context(SmokeThrow.Cloud.class);
    if (cloud == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    PlayerRef player = use.player();
    Loc center = cloud.center();
    int radius = (int) Math.ceil(cloud.radius()) + 1;
    int height = byLevel(c.heightByLevel, use.level());
    int ticks = byLevel(c.ticksByLevel, use.level());
    List<BlockRef> cells = plan(player, center, radius, height);
    if (cells.isEmpty()) {
      return Outcome.MISSED;
    }
    List<TemporaryTerrain.Lease> previous = cages.remove(player.uuid());
    if (previous != null) {
      previous.forEach(TemporaryTerrain.Lease::release);
    }
    List<TemporaryTerrain.Lease> cage = new CopyOnWriteArrayList<>();
    int batch = Math.max(1, c.buildBlocksPerTick);
    int batches = (cells.size() + batch - 1) / batch;
    lay(player, cage, cells.subList(0, Math.min(batch, cells.size())), ticks);
    if (cage.isEmpty() && batches <= 1) {
      return Outcome.MISSED;
    }
    cages.put(player.uuid(), cage);
    for (int index = 1; index < batches; index++) {
      List<BlockRef> part = cells.subList(index * batch, Math.min(cells.size(), (index + 1) * batch));
      int delay = index;
      AdaptApi.scheduler().runAt(center, () -> {
        if (cages.get(player.uuid()) == cage) {
          lay(player, cage, part, ticks - delay);
        }
      }, delay);
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, center, cells.get(0).y(), radius, height, batches, ticks);
    addStat(player, "stealth.smoke-cage.cages", 1);
    return Outcome.QUIET;
  }

  /**
   * The ring's open cells, at most {@link Config#maxBlocks}: each column of the circle outline stands on the ground near
   * the cloud, the cells ordered row by row and round the circle within a row, so the glass climbs in a spiral.
   */
  private List<BlockRef> plan(PlayerRef player, Loc center, int radius, int height) {
    Config c = getConfig();
    WorldRef world = center.world();
    ChalkWandItem.Point middle = new ChalkWandItem.Point(center.blockX(), center.blockY(), center.blockZ());
    ChalkWandItem.Plan circle = new ChalkWandItem.Plan(world.uid(),
        List.of(middle, new ChalkWandItem.Point(middle.x() + radius, middle.y(), middle.z())), ChalkWandItem.Plane.XZ);
    List<ChalkWandItem.Point> columns = new ArrayList<>(ArchitectChalkFill.fill(ChalkWandItem.Mode.CIRCLE, circle,
        ArchitectChalkFill.Shape.OUTLINE, 1, 1, radius));
    columns.sort(Comparator.comparingDouble((ChalkWandItem.Point column) ->
        Math.atan2(column.z() + 0.5D - center.z(), column.x() + 0.5D - center.x())));
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < height; up++) {
      rows.add(new ArrayList<>());
    }
    for (ChalkWandItem.Point column : columns) {
      int ground = ground(world, column.x(), center.blockY(), column.z());
      if (ground == Integer.MIN_VALUE) {
        continue;
      }
      for (int up = 0; up < height && ground + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(column.x(), ground + up, column.z());
        if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && canBlockPlace(player, cell.location())) {
          rows.get(up).add(cell);
        }
      }
    }
    List<BlockRef> cells = new ArrayList<>();
    rows.forEach(cells::addAll);
    return cells.size() > c.maxBlocks ? new ArrayList<>(cells.subList(0, c.maxBlocks)) : cells;
  }

  /** The first open cell standing on a solid block from a little above {@code y} down; MIN_VALUE when none. */
  private int ground(WorldRef world, int x, int y, int z) {
    Config c = getConfig();
    for (int at = y + c.snapUp; at >= y - c.snapDown; at--) {
      if (at - 1 < world.minHeight() || at >= world.maxHeight()) {
        continue;
      }
      BlockRef cell = world.blockAt(x, at, z);
      if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  private void lay(PlayerRef player, List<TemporaryTerrain.Lease> cage, List<BlockRef> cells, int ticks) {
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      changes.add(new TemporaryTerrain.BlockChange(cell, glass));
    }
    TemporaryTerrain.Lease lease = terrain.place(player, changes, Math.max(1, ticks), TemporaryTerrain.Rules.standard());
    if (lease != null) {
      cage.add(lease);
    }
  }

  /** Chalk traces the ring as it climbs; smoke presses against the inside of the glass. */
  private void cue(PlayerRef player, Loc center, int floorY, int radius, int height, int buildTicks, int ticks) {
    Loc floor = new Loc(center.world(), center.x(), floorY, center.z());
    FxArgs args = FxArgs.builder().number("radius", radius).integer("height", height).integer("build", buildTicks)
        .integer("ticks", ticks).build();
    cue(floor, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
      emitter.ring(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.7F), radius, 24, 0.1D)
          .ring(Particles.dust(SkillMaterial.STEALTH_SMOKE, 0.9F), radius - 0.8D, 16, 0.8D)
          .sound(Sounds.BLOCK_WOODEN_BUTTON_CLICK_ON, 0.5F, 1.4F)
          .sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 0.8F);
    });
  }

  @ConfigDescription("A Smoke Pellet raises a ring of temporary tinted glass round its cloud, boxing in what the smoke blinds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ring height in blocks at levels 1, 2 and 3.", impact = "Higher values stop jumping and tall mobs.")
    int[] heightByLevel = {2, 2, 3};
    @ConfigDoc(value = "How long the ring stands at levels 1, 2 and 3, in ticks.", impact = "Higher values hold the cage longer.")
    int[] ticksByLevel = {80, 120, 160};
    @ConfigDoc(value = "Most glass blocks one cage places.", impact = "Bounds the blocks a single throw changes.")
    int maxBlocks = 128;
    @ConfigDoc(value = "Most ring blocks placed in one tick.", impact = "Lower values make the ring climb slower.")
    int buildBlocksPerTick = 16;
    @ConfigDoc(value = "Blocks above the cloud a ring column may stand.", impact = "Higher values follow rising ground further.")
    int snapUp = 1;
    @ConfigDoc(value = "Blocks below the cloud a ring column may stand.", impact = "Higher values follow falling ground further.")
    int snapDown = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{12_000L, 10_000L, 8_000L};
    }
  }
}
