package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Agility, second ability: a smash after a Wall Jump release adds the latch height to the fall. */
public final class WallPlantSmash extends PairAbility<WallPlantSmash.Config> {
  private static final Id CUE_SCUFF = Id.adapt("kinetics/wall_scuff");
  private static final Id CUE_PLANT = Id.adapt("kinetics/wall_plant_smash");
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  /** Vanilla's least fall distance for a mace smash. */
  private static final double SMASH_FALL = 1.5D;
  private final Map<UUID, Latch> latches = playerState();

  public WallPlantSmash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
    requires(AgilityWallJump.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().bonusBlocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    PlayerRef p = e.player();
    if (e.isSneaking() || p.isOnGround() || getActiveLevel(p) <= 0 || KineticsKit.learned(AgilityWallJump.ID, p) <= 0
        || !besideWall(p)) {
      return;
    }
    latches.put(p.uuid(), new Latch(heightAboveGround(p), System.currentTimeMillis()));
    cue(p.location().add(0D, 0.6D, 0D), KineticsKit.cue(CUE_SCUFF, this), FxPriority.TRAIL, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
  }

  /** Before the hit: Paper reads the fall for the smash damage first and posts the smash attempt only after the hit. */
  @Handle(priority = EventPriority.HIGH)
  public void on(PrePlayerAttackEntityEvent e) {
    PlayerRef p = e.player();
    if (!e.willAttack() || !(e.attacked() instanceof LivingRef target) || p.fallDistance() <= SMASH_FALL || p.isGliding()
        || !ItemKinds.isMace(p.inventory().mainHand()) || getActiveLevel(p) <= 0) {
      return;
    }
    Latch latch = latches.get(p.uuid());
    if (latch == null || System.currentTimeMillis() - latch.at() > getConfig().windowMillis) {
      return;
    }
    fire(p, target, p.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Latch latch = latches.remove(p.uuid());
    if (latch == null || latch.height() <= 0D) {
      return Outcome.MISSED;
    }
    double bonus = Math.min(byLevel(getConfig().bonusBlocksByLevel, use.level()), latch.height());
    p.setFallDistance((float) (p.fallDistance() + bonus));
    cue(p.location(), KineticsKit.cue(CUE_PLANT, this), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.CLOUD, 6, 0, 0.1D, 0, 0.2D, 0.03D));
    return Outcome.INSTANT;
  }

  private static boolean besideWall(PlayerRef p) {
    BlockRef feet = p.world().blockAt(p.location());
    for (BlockFace side : SIDES) {
      if (feet.relative(side).isSolid() || feet.relative(side).relative(BlockFace.UP).isSolid()) {
        return true;
      }
    }
    return false;
  }

  private double heightAboveGround(PlayerRef p) {
    BlockRef below = p.world().blockAt(p.location());
    int limit = (int) Math.ceil(byLevel(getConfig().bonusBlocksByLevel, 3)) + 2;
    for (int depth = 1; depth <= limit; depth++) {
      BlockRef block = below.relative(BlockFace.DOWN, depth);
      if (block.isSolid()) {
        return p.location().y() - (block.y() + 1D);
      }
    }
    return limit;
  }

  private record Latch(double height, long at) {
  }

  @ConfigDescription("A mace smash after a Wall Jump release adds the latch height to the smash fall.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most fall distance added to the smash at levels 1, 2 and 3, in blocks.", impact = "Higher values let short walls give harder smashes.")
    double[] bonusBlocksByLevel = {3D, 5D, 7D};
    @ConfigDoc(value = "Time after the wall release in which a smash still counts, in milliseconds.", impact = "Higher values allow longer drops after the latch.")
    long windowMillis = 4000L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
