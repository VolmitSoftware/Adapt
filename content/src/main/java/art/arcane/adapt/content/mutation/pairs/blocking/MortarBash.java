package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BashLanded;
import art.arcane.adapt.content.adaptation.blocking.BlockingBulwarkBash;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Blocking leading Architect, second ability: every landed shield bash slams the target into masonry. A block from
 * your inventory is laid behind it when no wall stands there, and a mob is then bricked in at the feet for a few
 * seconds. Players take the damage and a short slow and are never walled in.
 */
public final class MortarBash extends ShieldAbility<MortarBash.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final BlockFace[] SIDES = {BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST};
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "blocking-architect-mortar-bash");
  private final BlockLedger ledger = new BlockLedger(this);
  private final Map<UUID, List<Cage>> cages = playerState();

  public MortarBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brick"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Map.Entry<UUID, List<Cage>> entry : cages.entrySet()) {
      PlayerRef owner = AdaptApi.platform().host().player(entry.getKey());
      for (Cage cage : List.copyOf(entry.getValue())) {
        close(owner, cage, true);
      }
    }
    cages.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().slamDamageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().cellTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    Vec3 push = target.location().position().subtract(p.location().position()).withY(0D);
    if (push.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 along = push.normalize();
    int level = use.level();
    Id type = BlockLedger.pick(p);
    AbilityDamage.deal(target, byLevel(getConfig().slamDamageByLevel, level), p);
    if (target instanceof PlayerRef) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
    } else if (!TargetRules.isBoss(target) && !TargetRules.claimed(target)) {
      if (type != null) {
        AdaptApi.scheduler().runEntity(target, () -> brick(p, target, along, type, level));
      }
    }
    GuardFx.cue(this, target, BlockingDeclarations.CUE_MORTAR_BASH, FxArgs.builder().vector("direction", along)
            .id("block", type == null ? Id.minecraft("stone") : type).build(),
        FxPriority.COMBAT, p, (FxEmitter fx) -> fx
            .dustBurst(SkillMaterial.ARCHITECT_MORTAR, 4, 0.3D, 0.7F)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.0F, Sounds.BLOCK_STONE_PLACE, 0.7F, 0.8F));
    return Outcome.INSTANT;
  }

  /** Centres the target in its block, then bricks it in: a stone is never laid where a body still stands. */
  private void brick(PlayerRef p, LivingRef target, Vec3 along, Id type, int level) {
    Loc at = target.location();
    BlockRef feet = target.world().blockAt(at.blockX(), at.blockY(), at.blockZ());
    if (!feet.isPassable() || !p.isValid()) {
      lay(p, target, feet, along, type, level);
      return;
    }
    target.teleport(new Loc(at.world(), feet.x() + 0.5D, at.y(), feet.z() + 0.5D, at.yaw(), at.pitch()), TeleportCause.PLUGIN)
        .whenComplete((Boolean moved, Throwable failure) ->
            AdaptApi.scheduler().runEntity(target, () -> lay(p, target, feet, along, type, level)));
  }

  /** Lays the backstop when no wall stands behind the target, then closes the open sides and the roof of its cell. */
  private void lay(PlayerRef p, LivingRef target, BlockRef feet, Vec3 along, Id type, int level) {
    Config c = getConfig();
    List<BlockRef> wanted = new ArrayList<>();
    BlockRef behind = target.world().blockAt(feet.x() + (int) Math.round(along.x()), feet.y(), feet.z() + (int) Math.round(along.z()));
    if (!wallBehind(target, along) && open(behind)) {
      wanted.add(behind);
    }
    int caged = 0;
    for (BlockFace side : SIDES) {
      BlockRef cell = feet.relative(side);
      if (open(cell) && !wanted.contains(cell) && caged < c.maxBricks) {
        wanted.add(cell);
        caged++;
      }
    }
    BlockRef roof = feet.relative(0, c.roofHeight, 0);
    if (open(roof) && caged < c.maxBricks) {
      wanted.add(roof);
    }
    int fits = Math.min(wanted.size(), BlockLedger.carried(p, type));
    if (fits <= 0) {
      return;
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(type);
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(fits);
    for (BlockRef cell : wanted.subList(0, fits)) {
      changes.add(new TemporaryTerrain.BlockChange(cell, state));
    }
    int ticks = byLevel(c.cellTicksByLevel, level);
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 1, true, true,
        (BlockRef broken) -> ledger.lose(p, type, 1));
    TemporaryTerrain.Lease lease = terrain.place(p, changes, ticks + c.leaseMarginTicks, rules);
    if (lease == null) {
      return;
    }
    int placed = lease.cells().size();
    if (placed <= 0 || !ledger.take(p, type, placed)) {
      lease.release();
      return;
    }
    Cage cage = new Cage(p.uuid(), type, lease, feet.center());
    cages.computeIfAbsent(p.uuid(), (UUID ignored) -> new CopyOnWriteArrayList<>()).add(cage);
    if (!AdaptApi.scheduler().runEntity(p, () -> close(p, cage, true), ticks, () -> close(p, cage, false))) {
      close(p, cage, true);
    }
  }

  /** Whether a solid block stands within two blocks behind the target, at its feet or head. */
  private boolean wallBehind(LivingRef target, Vec3 along) {
    for (int step = 1; step <= getConfig().wallReach; step++) {
      Loc at = target.location().add(along.multiply(step));
      for (int up = 0; up <= 1; up++) {
        if (target.world().blockAt(at.blockX(), at.blockY() + up, at.blockZ()).isSolid()) {
          return true;
        }
      }
    }
    return false;
  }

  private static boolean open(BlockRef cell) {
    return cell.isAir() || cell.isReplaceable();
  }

  /** Takes the bricks down; {@code pay} hands back the ones still standing. */
  private void close(PlayerRef p, Cage cage, boolean pay) {
    if (cage.closed) {
      return;
    }
    cage.closed = true;
    List<Cage> held = cages.get(cage.owner);
    if (held != null) {
      held.remove(cage);
    }
    int standing = cage.lease.cells().size();
    cage.lease.release();
    if (pay && p != null && standing > 0) {
      ledger.pay(p, cage.type, standing, cage.site);
      GuardFx.cue(this, cage.site, BlockingDeclarations.CUE_REDOUBT_FOLD, FxArgs.builder().id("block", cage.type).build(),
          FxPriority.AMBIENT, p, (FxEmitter fx) -> fx
              .dustBurst(SkillMaterial.ARCHITECT_MORTAR, 3, 0.3D, 0.6F)
              .sound(Sounds.BLOCK_STONE_BREAK, 0.4F, 1.0F));
    }
  }

  /** A player who leaves keeps their bricks owed; the ledger pays them when they rejoin. */
  @Handle(priority = EventPriority.MONITOR)
  public void left(PlayerQuitEvent e) {
    List<Cage> held = cages.get(e.player().uuid());
    if (held != null) {
      for (Cage cage : List.copyOf(held)) {
        close(e.player(), cage, false);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void joined(PlayerJoinEvent e) {
    List<Cage> held = cages.get(e.player().uuid());
    if ((held == null || held.isEmpty()) && terrain.live(e.player()) == 0) {
      ledger.settle(e.player());
    }
  }

  /** The bricks around one slammed mob and the lease that holds them. */
  private static final class Cage {
    private final UUID owner;
    private final Id type;
    private final TemporaryTerrain.Lease lease;
    private final Loc site;
    private volatile boolean closed;

    private Cage(UUID owner, Id type, TemporaryTerrain.Lease lease, Loc site) {
      this.owner = owner;
      this.type = type;
      this.lease = lease;
      this.site = site;
    }
  }

  @ConfigDescription("Every landed shield bash slams the target into masonry: a block is laid behind it when no wall stands there, and a mob is bricked in for a few seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra damage of the slam at levels 1, 2 and 3.", impact = "Higher values slam harder.")
    double[] slamDamageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the bricks around a mob stand at levels 1, 2 and 3.", impact = "Higher values hold the mob longer.")
    int[] cellTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Most bricks closing the cell around one mob, the backstop not counted.", impact = "Higher values let a cell be sealed on more sides.")
    int maxBricks = 6;
    @ConfigDoc(value = "Blocks behind the target searched for a wall before one is laid.", impact = "Higher values lay fewer backstops.")
    int wallReach = 2;
    @ConfigDoc(value = "Height above the mob's feet of the roof block that stops it jumping out.", impact = "Lower values leave less headroom.")
    int roofHeight = 2;
    @ConfigDoc(value = "Ticks a bashed player is slowed.", impact = "Higher values slow players longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of a bashed player, 0 for Slowness I.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Extra ticks the bricks are kept past their time if the fold fails.", impact = "Higher values leave bricks standing longer after a failure.")
    int leaseMarginTicks = 20;
  }
}
