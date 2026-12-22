package art.arcane.adapt.content.mutation.pairs.ranged;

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
import art.arcane.adapt.content.adaptation.architect.ArchitectBuilds;
import art.arcane.adapt.content.adaptation.architect.ArchitectPlacement;
import art.arcane.adapt.content.adaptation.ranged.RangedKeys;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Architect, third ability: the Bow Key on the ground pushes the archer up on a column of temporary
 * blocks topped with a floor and a parapet open toward where they look. The tower stands a while, then folds down one
 * block at a time with the archer riding the top, and sets them down at the base.
 */
public final class Watchtower extends PairAbility<Watchtower.Config> {
  static final String JOURNAL = "ranged-architect-watchtower";
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");
  private static final double LIFT_CLEARANCE = 1.05D;
  private static final double COLUMN_DRIFT = 0.8D;
  private static final double RIDING_GAP = 0.6D;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, JOURNAL);
  private final Map<UUID, Tower> towers = playerState();

  public Watchtower(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tinted_glass"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Tower tower : List.copyOf(towers.values())) {
      tower.collapse();
    }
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
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerSwapHandItemsEvent e) {
    PlayerRef player = e.player();
    if (getActiveLevel(player) <= 0 || !player.isOnGround()) {
      return;
    }
    PlayerRef pressed = RangedKeys.bowKey(e, this);
    if (pressed != null) {
      fire(pressed, null, pressed.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Loc feet = player.location();
    BlockRef base = player.world().blockAt(feet.blockX(), feet.blockY(), feet.blockZ());
    if (!player.isOnGround() || terrain.owns(base.relative(BlockFace.DOWN))) {
      return Outcome.MISSED;
    }
    int most = byLevel(getConfig().heightByLevel, use.level());
    int height = Math.min(most, headroom(base, most + 2) - 2);
    BlockStateRef state = material(player.inventory().offHand());
    if (height < 1 || state == null) {
      return Outcome.MISSED;
    }
    Tower old = towers.remove(player.uuid());
    if (old != null) {
      old.collapse();
    }
    int life = byLevel(getConfig().lifeTicksByLevel, use.level());
    Tower tower = new Tower(player, base, height, state, life, look(feet));
    towers.put(player.uuid(), tower);
    tower.lift();
    tower.task = AdaptApi.scheduler().repeatEntity(player, tower::tick, 1L, 1L, tower::collapse);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    addStat(player, "ranged.watchtower.towers", 1);
    return Outcome.QUIET;
  }

  /** Open cells straight up from {@code base}, the feet cell first, counting at most {@code most}. */
  static int headroom(BlockRef base, int most) {
    int clear = 0;
    while (clear < most) {
      BlockRef cell = base.relative(0, clear, 0);
      if (!cell.isAir() && !cell.isReplaceable()) {
        break;
      }
      clear++;
    }
    return clear;
  }

  /** The off-hand block when it is a full solid block, else tinted glass; the off hand is only the look. */
  private static @Nullable BlockStateRef material(@Nullable ItemRef off) {
    BlockStateRef held = off != null && ArchitectPlacement.placeable(off) ? ArchitectBuilds.placedState(off) : null;
    return held != null ? held : AdaptApi.platform().host().items().blockState(TINTED_GLASS);
  }

  /** The ring cell offset, one of the eight around the column, nearest the direction the player looks. */
  private static int[] look(Loc feet) {
    Vec3 dir = feet.direction().withY(0D);
    if (dir.lengthSquared() < 1.0E-6D) {
      return new int[]{0, 1};
    }
    double angle = Math.atan2(dir.z(), dir.x());
    double turn = Math.round(angle / (Math.PI / 4D)) * (Math.PI / 4D);
    return new int[]{(int) Math.round(Math.cos(turn)), (int) Math.round(Math.sin(turn))};
  }

  private void cueLevel(PlayerRef player, BlockRef cell, BlockStateRef state, boolean parapet, int[] gap) {
    cue(cell.center().add(0D, 0.5D, 0D), new FxCue(RangedPairCues.WATCHTOWER, FxArgs.builder().id("block", state.type())
            .flag("parapet", parapet).vector("gap", new Vec3(gap[0], 0D, gap[1])).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(state), 6, 0D, 0D, 0D, parapet ? 1.2D : 0.4D, 0D)
            .particle(Particles.dust(SkillMaterial.ARCHITECT_CHALK, 0.6F), 3, 0D, 0.05D, 0D, 0.3D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, parapet ? 0.9F : 1.0F));
  }

  private void cueFold(PlayerRef player, BlockRef cell, BlockStateRef state) {
    cue(cell.center(), new FxCue(RangedPairCues.WATCHTOWER_FOLD, FxArgs.builder().id("block", state.type()).build()),
        FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.blockCrack(state), 8, 0D, 0D, 0D, 0.45D, 0D)
            .sound(Sounds.BLOCK_STONE_BREAK, 0.6F, 1.0F));
  }

  private enum Phase { BUILD, STAND, FOLD }

  /** One tower: built level by level under the rising player, standing for its life, then folded under them. */
  private final class Tower {
    private final PlayerRef player;
    private final BlockRef base;
    private final BlockStateRef state;
    private final int life;
    private final int[] gap;
    private final List<TemporaryTerrain.Lease> column = new ArrayList<>();
    private Phase phase = Phase.BUILD;
    private int height;
    private int sinceLift;
    private int lifts;
    private int standing;
    private int sinceFold;
    private @Nullable TemporaryTerrain.Lease crown;
    private @Nullable TaskHandle task;
    private boolean done;

    Tower(PlayerRef player, BlockRef base, int height, BlockStateRef state, int life, int[] gap) {
      this.player = player;
      this.base = base;
      this.height = height;
      this.state = state;
      this.life = life;
      this.gap = gap;
    }

    void lift() {
      player.setVelocity(new Vec3(0D, getConfig().liftVelocity, 0D));
      sinceLift = 0;
      lifts++;
    }

    void tick() {
      if (!player.isValid() || !player.isOnline() || !player.world().equals(base.world())) {
        collapse();
        return;
      }
      switch (phase) {
        case BUILD -> build();
        case STAND -> {
          if (++standing >= life) {
            if (crown != null) {
              crown.release();
              crown = null;
            }
            phase = Phase.FOLD;
            sinceFold = getConfig().foldStepTicks;
          }
        }
        case FOLD -> fold();
      }
    }

    private void build() {
      sinceLift++;
      Loc feet = player.location();
      if (column.size() >= height || drift(feet) > COLUMN_DRIFT || lifts > height + getConfig().spareLifts) {
        crown();
        return;
      }
      BlockRef next = base.relative(0, column.size(), 0);
      if (feet.y() < next.y() + LIFT_CLEARANCE) {
        if (sinceLift >= getConfig().stepTicks) {
          lift();
        }
        return;
      }
      TemporaryTerrain.Lease lease = terrain.place(player, List.of(new TemporaryTerrain.BlockChange(next, state)),
          leaseTicks(), TemporaryTerrain.Rules.standard());
      if (lease == null) {
        height = column.size();
        crown();
        return;
      }
      column.add(lease);
      player.setFallDistance(0F);
      cueLevel(player, next, state, false, gap);
      if (column.size() < height && sinceLift >= getConfig().stepTicks) {
        lift();
      }
    }

    /** Lays the floor round the top block and the waist-high ring above it, with the gap toward the look. */
    private void crown() {
      if (column.isEmpty()) {
        finish();
        return;
      }
      BlockRef peak = base.relative(0, column.size() - 1, 0);
      List<TemporaryTerrain.BlockChange> changes = new ArrayList<>();
      for (int up = 0; up <= 1; up++) {
        for (int dx = -1; dx <= 1; dx++) {
          for (int dz = -1; dz <= 1; dz++) {
            boolean centre = dx == 0 && dz == 0;
            boolean opening = up == 1 && dx == gap[0] && dz == gap[1];
            if (!centre && !opening) {
              changes.add(new TemporaryTerrain.BlockChange(peak.relative(dx, up, dz), state));
            }
          }
        }
      }
      crown = terrain.place(player, changes, leaseTicks(), TemporaryTerrain.Rules.standard());
      player.setFallDistance(0F);
      cueLevel(player, peak, state, true, gap);
      phase = Phase.STAND;
    }

    /**
     * Takes the top block away each fold step once the player stands on it, so they ride down a block at a time; a
     * player who left the top, or never settles on it within the wait, has the rest taken away at once.
     */
    private void fold() {
      if (++sinceFold < getConfig().foldStepTicks) {
        return;
      }
      if (column.isEmpty()) {
        finish();
        return;
      }
      BlockRef peak = base.relative(0, column.size() - 1, 0);
      Loc feet = player.location();
      double above = feet.y() - (peak.y() + 1D);
      boolean waitedOut = sinceFold > getConfig().foldStepTicks + getConfig().foldWaitTicks;
      if (drift(feet) > COLUMN_DRIFT || above < -RIDING_GAP || waitedOut) {
        collapse();
        return;
      }
      if (!player.isOnGround() || above > RIDING_GAP) {
        return;
      }
      sinceFold = 0;
      player.setFallDistance(0F);
      column.removeLast().release();
      cueFold(player, peak, state);
    }

    private double drift(Loc feet) {
      return Math.hypot(feet.x() - (base.x() + 0.5D), feet.z() - (base.z() + 0.5D));
    }

    /** The lease each block takes: its whole life plus the rise and fold, so the fold always comes first. */
    private int leaseTicks() {
      return life + (height + 2) * (getConfig().stepTicks + getConfig().foldStepTicks) + getConfig().spareLifts * 20;
    }

    /** Releases every block at once, as on quit, unload, a player who left the top or a new tower. */
    void collapse() {
      if (done) {
        return;
      }
      if (crown != null) {
        crown.release();
        crown = null;
      }
      for (TemporaryTerrain.Lease lease : column) {
        lease.release();
      }
      column.clear();
      finish();
    }

    private void finish() {
      if (done) {
        return;
      }
      done = true;
      player.setFallDistance(0F);
      if (task != null) {
        task.cancel();
      }
      towers.remove(player.uuid(), this);
    }
  }

  @ConfigDescription("The Bow Key on the ground raises a column of temporary blocks under you, topped with a parapet, that folds down after a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the tower lifts you at levels 1, 2 and 3.", impact = "Higher values give higher ground.")
    int[] heightByLevel = {4, 6, 8};
    @ConfigDoc(value = "Ticks the tower stands before it folds at levels 1, 2 and 3.", impact = "Higher values hold the high ground longer.")
    int[] lifeTicksByLevel = {600, 900, 1200};
    @ConfigDoc(value = "Ticks between lifts while the tower rises.", impact = "Lower values raise the tower faster.")
    int stepTicks = 3;
    @ConfigDoc(value = "Ticks between blocks as the tower folds.", impact = "Lower values set you down faster.")
    int foldStepTicks = 4;
    @ConfigDoc(value = "Upward velocity of each lift, in blocks per tick.", impact = "Higher values throw you higher per lift.")
    double liftVelocity = 0.42D;
    @ConfigDoc(value = "Ticks a fold step waits for you to land on the top block before the rest folds at once.", impact = "Higher values wait longer for a player jumping on the top.")
    int foldWaitTicks = 40;
    @ConfigDoc(value = "Lifts allowed beyond one per level before a tower that cannot rise stops where it is.", impact = "Higher values give a blocked or lagging lift more tries.")
    int spareLifts = 3;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 50_000L, 40_000L};
    }
  }
}
