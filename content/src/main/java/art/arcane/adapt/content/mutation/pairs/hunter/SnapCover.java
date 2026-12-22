package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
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
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Hunter leading Architect, first ability: a shot from a living shooter raises a tinted glass wall square to the
 * shooter, two blocks out, that nothing can break or blow up, and puts the shooter on the blood trail.
 */
public final class SnapCover extends PairAbility<SnapCover.Config> {
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "hunter-snap-cover");
  private final Map<UUID, List<TemporaryTerrain.Lease>> walls = playerState();

  public SnapCover(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    walls.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** A projectile a living mob or another player shot hit the player; dispensers and own shots never count. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    if (e.hitEntity() instanceof PlayerRef player && e.projectile().shooter() instanceof LivingRef shooter
        && !shooter.uuid().equals(player.uuid()) && getActiveLevel(player) > 0) {
      fire(player, shooter, null, false, e);
    }
  }

  /** The wall is cover, not a quarry: no player can mine it while it stands. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockBreakEvent e) {
    if (terrain.owns(e.block())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef shooter) || !shooter.location().sameWorld(player.location())) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    Loc feet = player.location();
    Vec3 toward = new Vec3(shooter.location().x() - feet.x(), 0D, shooter.location().z() - feet.z());
    if (toward.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    toward = toward.normalize();
    boolean acrossZ = Math.abs(toward.x()) >= Math.abs(toward.z());
    int width = byLevel(c.widthByLevel, use.level());
    int ticks = byLevel(c.ticksByLevel, use.level());
    BlockRef middle = player.world().blockAt(feet.add(toward.x() * c.distance, 0D, toward.z() * c.distance).blockPos());
    List<List<BlockRef>> rows = plan(player, middle, acrossZ, width, c.height);
    if (rows.isEmpty()) {
      return Outcome.MISSED;
    }
    List<TemporaryTerrain.Lease> previous = walls.remove(player.uuid());
    if (previous != null) {
      previous.forEach(TemporaryTerrain.Lease::release);
    }
    List<TemporaryTerrain.Lease> wall = new CopyOnWriteArrayList<>();
    walls.put(player.uuid(), wall);
    for (int row = 0; row < rows.size(); row++) {
      List<BlockRef> cells = rows.get(row);
      int delay = row * c.rowDelayTicks;
      if (delay <= 0) {
        lay(player, wall, cells, ticks);
      } else {
        AdaptApi.scheduler().runAt(middle.location(), () -> {
          if (walls.get(player.uuid()) == wall) {
            lay(player, wall, cells, ticks - delay);
          }
        }, delay);
      }
    }
    boolean trailed = trail(player, shooter);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, middle, shooter, acrossZ, width, rows, trailed);
    addStat(player, "hunter.snap-cover.walls", 1);
    return Outcome.QUIET;
  }

  /** The open cells of the wall, bottom row first, each row left to right; only spots the player may build on. */
  private List<List<BlockRef>> plan(PlayerRef player, BlockRef middle, boolean acrossZ, int width, int height) {
    WorldRef world = middle.world();
    int first = -((width - 1) / 2);
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < height; up++) {
      List<BlockRef> row = new ArrayList<>();
      for (int offset = first; offset < first + width; offset++) {
        BlockRef cell = world.blockAt(middle.x() + (acrossZ ? 0 : offset), middle.y() + up,
            middle.z() + (acrossZ ? offset : 0));
        if ((cell.isAir() || cell.isReplaceable()) && !cell.isLiquid() && canBlockPlace(player, cell.location())) {
          row.add(cell);
        }
      }
      if (!row.isEmpty()) {
        rows.add(row);
      }
    }
    return rows;
  }

  private void lay(PlayerRef player, List<TemporaryTerrain.Lease> wall, List<BlockRef> cells, int ticks) {
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(cells.size());
    for (BlockRef cell : cells) {
      changes.add(new TemporaryTerrain.BlockChange(cell, glass));
    }
    TemporaryTerrain.Lease lease = terrain.place(player, changes, Math.max(1, ticks), TemporaryTerrain.Rules.standard());
    if (lease != null) {
      wall.add(lease);
    }
  }

  /** Living shooters other than players go on the blood trail at full length. */
  private static boolean trail(PlayerRef player, LivingRef shooter) {
    StalkersTrail stalkers = HunterKit.stalkers(player);
    return stalkers != null && !(shooter instanceof PlayerRef) && stalkers.refresh(player, shooter);
  }

  private void cue(PlayerRef player, BlockRef middle, EntityRef shooter, boolean acrossZ, int width,
                   List<List<BlockRef>> rows, boolean trailed) {
    Loc base = middle.location().add(0.5D, 0D, 0.5D);
    Loc to = FxAnchors.contact(shooter, base);
    Vec3 across = acrossZ ? new Vec3(0D, 0D, 1D) : new Vec3(1D, 0D, 0D);
    FxArgs args = FxArgs.builder().vector("across", across).integer("width", width).integer("rows", rows.size())
        .integer("rowTicks", getConfig().rowDelayTicks).vector("to", to.position()).flag("trailed", trailed).build();
    cue(base, new FxCue(HunterPairCues.SNAP_COVER, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          for (List<BlockRef> row : rows) {
            for (BlockRef cell : row) {
              emitter.particle(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.7F), 1, cell.x() + 0.5D - base.x(),
                  cell.y() + 0.5D - base.y(), cell.z() + 0.5D - base.z(), 0.2D, 0D);
            }
          }
          emitter.sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 0.9F).sound(Sounds.BLOCK_AMETHYST_BLOCK_CHIME, 0.3F, 1.2F);
        });
  }

  @ConfigDescription("A shot from a living shooter raises a tinted glass wall between you, and the shooter goes on your blood trail.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more of the shooters.")
    int[] widthByLevel = {3, 4, 5};
    @ConfigDoc(value = "Wall height in blocks.", impact = "Higher values stop lobbed shots better.")
    int height = 3;
    @ConfigDoc(value = "Blocks between you and the wall, toward the shooter.", impact = "Higher values put the wall further out.")
    double distance = 2D;
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the cover up longer.")
    int[] ticksByLevel = {100, 140, 180};
    @ConfigDoc(value = "Ticks between one row of glass and the next as the wall rises.", impact = "Higher values raise the wall slower.")
    int rowDelayTicks = 1;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 9_000L};
    }
  }
}
