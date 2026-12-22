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
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.adaptation.stealth.upgraded.UmbralForm;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.StealthDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.value.Box;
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
 * Stealth leading Architect, third ability. Sneak and swap hands with no decoy standing raises a tinted glass wall
 * square to your view a couple of blocks ahead; every mob whose sight line to you crosses it loses you, and a sneaking
 * Umbral Form player is veiled at once.
 */
public final class VanishingWall extends PairAbility<VanishingWall.Config> {
  static final Id CUE = StealthDeclarations.cue("vanishing_wall");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final double SIGHT_STEP = 0.25D;

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "stealth-vanishing-wall");
  private final Map<UUID, List<TemporaryTerrain.Lease>> walls = playerState();
  private Subscription key = Subscription.NONE;

  public VanishingWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("black_stained_glass_pane"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
    key = BindingRoute.on(this, StealthDeclarations.DECOY_SWAP, this::pressed);
  }

  @Override
  public void unregister() {
    key.cancel();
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
    statLore(v, getConfig().width + "x" + getConfig().height, 1);
    statLore(v, Format.duration(byLevel(getConfig().ticksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  /** Sneak and swap hands; the swap stays cancelled only when the wall rises. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (player.isSneaking() && BindingRoute.vanilla(player, StealthDeclarations.DECOY_SWAP) && pressed(player)) {
      e.setCancelled(true);
    }
  }

  /** A standing decoy keeps the press for Decoy Swap. */
  private boolean pressed(PlayerRef player) {
    return getActiveLevel(player) > 0 && StealthKit.decoy(player) == null && readyToFire(player)
        && fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    Loc feet = player.location();
    Vec3 look = new Vec3(feet.direction().x(), 0D, feet.direction().z());
    if (look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    boolean alongX = Math.abs(look.x()) >= Math.abs(look.z());
    int forwardX = alongX ? (look.x() > 0D ? 1 : -1) : 0;
    int forwardZ = alongX ? 0 : (look.z() > 0D ? 1 : -1);
    BlockRef middle = player.world().blockAt(feet.blockX() + forwardX * c.distance, feet.blockY(),
        feet.blockZ() + forwardZ * c.distance);
    List<List<BlockRef>> rows = plan(player, middle, alongX, c.width, c.height);
    if (rows.isEmpty()) {
      return Outcome.MISSED;
    }
    List<TemporaryTerrain.Lease> previous = walls.remove(player.uuid());
    if (previous != null) {
      previous.forEach(TemporaryTerrain.Lease::release);
    }
    List<TemporaryTerrain.Lease> wall = new CopyOnWriteArrayList<>();
    walls.put(player.uuid(), wall);
    int ticks = byLevel(c.ticksByLevel, use.level());
    lay(player, wall, rows.get(0), ticks);
    for (int row = 1; row < rows.size(); row++) {
      List<BlockRef> cells = rows.get(row);
      int delay = row * c.rowDelayTicks;
      boolean last = row == rows.size() - 1;
      AdaptApi.scheduler().runAt(middle.location(), () -> {
        if (walls.get(player.uuid()) == wall) {
          lay(player, wall, cells, ticks - delay);
          if (last) {
            covered(player, wall);
          }
        }
      }, delay);
    }
    if (rows.size() == 1) {
      covered(player, wall);
    }
    if (player.isSneaking()) {
      UmbralForm umbral = StealthKit.enabled(UmbralForm.ID, UmbralForm.class);
      if (umbral != null && umbral.getActiveLevel(player) > 0) {
        umbral.vanish(player, c.veilTicks);
      }
    }
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    cue(player, middle, alongX, rows.size());
    addStat(player, "stealth.vanishing-wall.walls", 1);
    return Outcome.QUIET;
  }

  /** The open cells of the wall, bottom row first, each row left to right; only spots the player may build on. */
  private List<List<BlockRef>> plan(PlayerRef player, BlockRef middle, boolean alongX, int width, int height) {
    WorldRef world = middle.world();
    int first = -((width - 1) / 2);
    List<List<BlockRef>> rows = new ArrayList<>();
    for (int up = 0; up < height && middle.y() + up < world.maxHeight(); up++) {
      List<BlockRef> row = new ArrayList<>();
      for (int offset = first; offset < first + width; offset++) {
        BlockRef cell = world.blockAt(middle.x() + (alongX ? 0 : offset), middle.y() + up,
            middle.z() + (alongX ? offset : 0));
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

  /** Mobs after the player whose sight line to the player runs through the standing wall lose the player now. */
  private void covered(PlayerRef player, List<TemporaryTerrain.Lease> wall) {
    double reach = getConfig().loseRange;
    Loc at = player.location();
    Box area = new Box(at.x() - reach, at.y() - reach, at.z() - reach, at.x() + reach, at.y() + reach, at.z() + reach);
    Vec3 eye = player.eyeLocation().position();
    for (EntityRef entity : at.world().entitiesIn(area, (EntityRef found) -> found instanceof MobRef)) {
      MobRef mob = (MobRef) entity;
      if (mob.target() != null && mob.target().uuid().equals(player.uuid())
          && crosses(at.world(), mob.eyeLocation().position(), eye)) {
        LoseTarget.drop(mob);
      }
    }
  }

  /** Whether the straight line from {@code from} to {@code to} passes through a cell of this ability's glass. */
  private boolean crosses(WorldRef world, Vec3 from, Vec3 to) {
    Vec3 along = to.subtract(from);
    double length = along.length();
    int steps = (int) Math.ceil(length / SIGHT_STEP);
    for (int step = 1; step < steps; step++) {
      Vec3 point = from.add(along.multiply(step / (double) steps));
      if (terrain.owns(world.blockAt((int) Math.floor(point.x()), (int) Math.floor(point.y()),
          (int) Math.floor(point.z())))) {
        return true;
      }
    }
    return false;
  }

  /** Mortar clicks run up the panes row by row; smoke curls over the top edge on the player's side. */
  private void cue(PlayerRef player, BlockRef middle, boolean alongX, int rows) {
    Config c = getConfig();
    Loc base = middle.location().add(0.5D, 0D, 0.5D);
    Vec3 across = alongX ? new Vec3(0D, 0D, 1D) : new Vec3(1D, 0D, 0D);
    Vec3 back = player.location().position().subtract(base.position()).withY(0D);
    FxArgs args = FxArgs.builder().vector("across", across).vector("back", back).integer("width", c.width)
        .integer("rows", rows).integer("rowTicks", c.rowDelayTicks).build();
    cue(base, new FxCue(CUE, args), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
      int half = c.width / 2;
      emitter.line(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), across.x() * half, rows, across.z() * half, 6)
          .line(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), -across.x() * half, rows, -across.z() * half, 6)
          .particle(Particles.dust(SkillMaterial.STEALTH_SMOKE, 1.0F), 6, back.x() * 0.2D, rows + 0.1D,
              back.z() * 0.2D, 0.6D, 0.01D)
          .sound(Sounds.BLOCK_GLASS_PLACE, 0.8F, 1.0F)
          .sound(Sounds.BLOCK_WOOL_PLACE, 0.4F, 0.7F);
    });
  }

  @ConfigDescription("Sneak and swap hands to raise a tinted glass wall ahead; mobs watching you through it lose you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Wall width in blocks.", impact = "Higher values cover more watchers.")
    int width = 5;
    @ConfigDoc(value = "Wall height in blocks.", impact = "Higher values stop lobbed shots and jumping mobs.")
    int height = 3;
    @ConfigDoc(value = "Blocks between you and the wall, the way you face.", impact = "Higher values put the wall further out.")
    int distance = 2;
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the cover up longer.")
    int[] ticksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Ticks between one row of glass and the next as the wall rises.", impact = "Higher values raise the wall slower.")
    int rowDelayTicks = 1;
    @ConfigDoc(value = "Mobs after you within this many blocks are checked for a sight line through the wall.", impact = "Higher values shake off farther watchers.")
    double loseRange = 24D;
    @ConfigDoc(value = "Ticks Umbral Form veils you at once when you raise the wall while sneaking.", impact = "Higher values keep you veiled longer even if seen.")
    int veilTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
