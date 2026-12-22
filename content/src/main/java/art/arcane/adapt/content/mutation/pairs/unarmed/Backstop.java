package art.arcane.adapt.content.mutation.pairs.unarmed;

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
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHolds;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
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

/**
 * Unarmed leading Architect, second ability: the clap raises a temporary tinted glass wall one block behind the nearest
 * creature in front of you, or a few blocks ahead as cover, and pushes the cone toward it. One wall per player; any
 * player punches a block out in one hit.
 */
public final class Backstop extends ClapAbility<Backstop.Config> {
  static final Id CUE = UnarmedDeclarations.cue("backstop");
  private static final Id TINTED_GLASS = Id.minecraft("tinted_glass");

  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "unarmed-architect-backstop");
  private final Map<UUID, TemporaryTerrain.Lease> walls = playerState();

  public Backstop(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stone_brick_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().widthByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().secondsByLevel, level) * 1000D, 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  protected void onRuntimeActivated() {
    super.onRuntimeActivated();
    terrain.start();
  }

  @Override
  public void unregister() {
    for (TemporaryTerrain.Lease wall : List.copyOf(walls.values())) {
      wall.release();
    }
    walls.clear();
    terrain.stop();
    super.unregister();
  }

  /** Whether a standing wall holds this block, for Hard Walls. */
  boolean raised(BlockRef block) {
    return terrain.owns(block);
  }

  /** Wall glass gives way to any player's first hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(BlockDamageEvent e) {
    if (terrain.owns(e.block())) {
      e.setInstaBreak(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    TemporaryTerrain.Lease wall = walls.remove(e.player().uuid());
    if (wall != null) {
      wall.release();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Config c = getConfig();
    Vec3 look = cardinal(UnarmedKit.flatLook(player));
    if (look.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    List<LivingRef> ahead = inCone(player);
    Loc feet = player.location();
    Loc base = ahead.isEmpty()
        ? feet.add(look.multiply(c.fallbackDistance))
        : ahead.getFirst().location().add(look.multiply((ahead.getFirst().width() / 2D) + c.behind));
    int width = byLevel(c.widthByLevel, use.level());
    List<TemporaryTerrain.BlockChange> changes = plan(player, base, look, width);
    TemporaryTerrain.Lease old = walls.remove(player.uuid());
    if (old != null) {
      old.release();
    }
    TemporaryTerrain.Lease wall = changes.isEmpty() ? null : terrain.place(player, changes,
        byLevel(c.secondsByLevel, use.level()) * 20, new TemporaryTerrain.Rules(false, true, c.playerGap, true, true, null));
    if (wall == null) {
      return Outcome.MISSED;
    }
    walls.put(player.uuid(), wall);
    push(player);
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    Loc floor = new Loc(base.world(), base.blockX() + 0.5D, wall.cells().isEmpty() ? base.y() : lowest(wall.cells()),
        base.blockZ() + 0.5D);
    cue(floor, new FxCue(CUE, FxArgs.builder().vector("direction", look.multiply(-1D)).integer("width", width)
            .integer("height", c.height).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.dust(SkillMaterial.ARCHITECT_MORTAR, 0.8F), 6, 0D, 0.1D, 0D, width / 4D, 0.02D)
            .sound(Sounds.BLOCK_AMETHYST_BLOCK_PLACE, 0.8F, 1F)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.7F, 0.7F));
    return Outcome.QUIET;
  }

  /** The clap's push counts as sending each creature flying, so Hard Walls follows it into the wall. */
  @Override
  protected void pushed(PlayerRef player, List<LivingRef> hits) {
    UnarmedHolds.shoved(player, hits);
  }

  /** The wall's cells across {@code facing}, centred on {@code base}, each column standing on the ground there. */
  private List<TemporaryTerrain.BlockChange> plan(PlayerRef player, Loc base, Vec3 facing, int width) {
    Config c = getConfig();
    WorldRef world = base.world();
    BlockStateRef glass = AdaptApi.platform().host().items().blockState(TINTED_GLASS);
    int sideX = (int) Math.round(-facing.z());
    int sideZ = (int) Math.round(facing.x());
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(width * c.height);
    for (int offset = -(width / 2); offset <= (width - 1) / 2; offset++) {
      int x = base.blockX() + (sideX * offset);
      int z = base.blockZ() + (sideZ * offset);
      int ground = ground(world, x, base.blockY(), z);
      for (int up = 0; ground != Integer.MIN_VALUE && up < c.height && ground + up < world.maxHeight(); up++) {
        BlockRef cell = world.blockAt(x, ground + up, z);
        if (cell.isAir() && canBlockPlace(player, cell.location())) {
          changes.add(new TemporaryTerrain.BlockChange(cell, glass));
        }
      }
    }
    return changes;
  }

  private int ground(WorldRef world, int x, int y, int z) {
    for (int at = y + getConfig().snapUp; at >= y - getConfig().snapDown; at--) {
      if (at - 1 >= world.minHeight() && at < world.maxHeight() && world.blockAt(x, at, z).isAir()
          && world.blockAt(x, at - 1, z).isSolid()) {
        return at;
      }
    }
    return Integer.MIN_VALUE;
  }

  private static double lowest(List<BlockRef> cells) {
    int low = Integer.MAX_VALUE;
    for (BlockRef cell : cells) {
      low = Math.min(low, cell.y());
    }
    return low;
  }

  /** The block axis nearest a flat look, so the wall lies along the grid with no corner gaps. */
  private static Vec3 cardinal(Vec3 look) {
    if (look.lengthSquared() < 1.0E-6D) {
      return Vec3.ZERO;
    }
    return Math.abs(look.x()) >= Math.abs(look.z())
        ? new Vec3(Math.signum(look.x()), 0D, 0D)
        : new Vec3(0D, 0D, Math.signum(look.z()));
  }

  @ConfigDescription("The clap raises a glass wall behind the creature in front of you and pushes it toward the wall.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Wall width at levels 1, 2 and 3, in blocks.", impact = "Higher values cover more of the fight.")
    int[] widthByLevel = {5, 5, 7};
    @ConfigDoc(value = "Wall height in blocks.", impact = "Higher values stop more jumps and shots.")
    int height = 3;
    @ConfigDoc(value = "How long the wall stands at levels 1, 2 and 3, in seconds.", impact = "Higher values keep the cover up longer.")
    int[] secondsByLevel = {6, 8, 10};
    @ConfigDoc(value = "Blocks behind the creature's back the wall rises.", impact = "Higher values leave more room before the slam.")
    double behind = 1D;
    @ConfigDoc(value = "Blocks ahead the wall rises when no creature is in front.", impact = "Higher values raise the cover further out.")
    double fallbackDistance = 3D;
    @ConfigDoc(value = "Blocks of wall left open round other players.", impact = "Higher values leave wider gaps.")
    int playerGap = 1;
    @ConfigDoc(value = "Blocks above the spot a wall column may stand.", impact = "Higher values follow rising ground further.")
    int snapUp = 2;
    @ConfigDoc(value = "Blocks below the spot a wall column may stand.", impact = "Higher values follow falling ground further.")
    int snapDown = 4;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 7_000L, 6_000L};
    }
  }
}
