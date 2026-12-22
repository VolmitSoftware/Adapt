package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeVein;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.Burial;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Blocking leading Pickaxe, second ability: a parry under a natural rock ceiling drops a slab of it on the attacker,
 * burying a mob to the head, and lifts the stone back afterwards. Loose or wet rock above or beside the slab refuses it.
 */
public final class CeilingDebt extends ShieldAbility<CeilingDebt.Config> {
  private static final Set<String> FALLING = Set.of("sand", "red_sand", "gravel", "suspicious_sand", "suspicious_gravel",
      "anvil", "chipped_anvil", "damaged_anvil", "pointed_dripstone", "dragon_egg", "scaffolding");
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "blocking-pickaxe-ceiling");

  public CeilingDebt(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"), Hook.PARRY);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    int size = byLevel(c.sizeByLevel, level);
    statLore(v, size + "x" + size, 1);
    statLore(v, Format.f(byLevel(c.damageByLevel, level), 0), 2);
    statLore(v, Format.duration(byLevel(c.buryTicksByLevel, level) * 50D, 1), 3);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    terrain.stop();
    super.unregister();
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && attacker.isValid() && !attacker.isDead() && canDamageTarget(defender, attacker)) {
      fire(defender, attacker, attacker.location(), false, hit);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    if (!(use.target() instanceof LivingRef attacker) || !attacker.isValid() || attacker.isDead()) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int size = byLevel(c.sizeByLevel, use.level());
    List<BlockRef> slab = slab(attacker, size);
    if (slab == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> loose = new ArrayList<>();
    for (BlockRef cell : slab) {
      if (!PickaxeVein.isOre(cell.type())) {
        loose.add(cell);
      }
    }
    int bury = byLevel(c.buryTicksByLevel, use.level());
    TemporaryTerrain.Lease lease = loose.isEmpty() ? null : terrain.dig(p, loose, bury + c.restoreGraceTicks,
        new TemporaryTerrain.Rules(true, false, 0, false, true, null));
    if (lease == null) {
      return Outcome.MISSED;
    }
    BlockRef above = slab.get(0);
    Id stone = above.type();
    double damage = byLevel(c.damageByLevel, use.level());
    AdaptApi.scheduler().runEntity(attacker, () -> {
      if (attacker.isValid() && !attacker.isDead()) {
        AbilityDamage.deal(attacker, damage, p);
        if (!(attacker instanceof PlayerRef)) {
          Burial.bury(attacker, c.buryDepth, bury, p, () -> {
          });
        }
      }
    });
    Loc at = lease.cells().get(0).location();
    AdaptApi.scheduler().runAt(at, () -> close(p, lease), bury);
    addStat(p, "blocking.ceiling-debt.cave-ins", 1);
    GuardFx.cue(this, attacker, BlockingDeclarations.CUE_CEILING_DEBT,
        FxArgs.builder().id("block", stone).integer("size", size).number("drop", above.y() - attacker.location().y())
            .integer("ticks", bury).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(attacker.world().blockAt(attacker.location().add(0D, -1D, 0D)).state()), 24, 0,
                attacker.height(), 0.6D, 0.6D, 0.05D)
            .sound(Sounds.BLOCK_STONE_BREAK, 1.0F, 0.7F)
            .sound(Sounds.BLOCK_POINTED_DRIPSTONE_LAND, 0.6F, 0.8F));
    return Outcome.QUIET;
  }

  /**
   * The ceiling cells over the attacker, the one straight above first, or null when there is no natural rock ceiling in
   * reach or anything loose, wet or placed sits in, above or beside it.
   */
  private @Nullable List<BlockRef> slab(LivingRef attacker, int size) {
    Config c = getConfig();
    Loc foot = attacker.location();
    WorldRef world = attacker.world();
    int start = foot.blockY() + (int) Math.ceil(attacker.height());
    BlockRef ceiling = null;
    for (int y = start; y <= start + c.reach && y < world.maxHeight(); y++) {
      BlockRef block = world.blockAt(foot.blockX(), y, foot.blockZ());
      if (!block.isPassable() || block.isLiquid()) {
        ceiling = block;
        break;
      }
    }
    if (ceiling == null) {
      return null;
    }
    int x0 = size % 2 == 0 ? (int) Math.floor(foot.x() - 0.5D) - (size / 2 - 1) : foot.blockX() - size / 2;
    int z0 = size % 2 == 0 ? (int) Math.floor(foot.z() - 0.5D) - (size / 2 - 1) : foot.blockZ() - size / 2;
    List<BlockRef> slab = new ArrayList<>();
    slab.add(ceiling);
    for (int x = x0 - 1; x <= x0 + size; x++) {
      for (int z = z0 - 1; z <= z0 + size; z++) {
        BlockRef cell = world.blockAt(x, ceiling.y(), z);
        boolean inside = x >= x0 && x < x0 + size && z >= z0 && z < z0 + size;
        if (!inside) {
          if (unsteady(cell) || unsteady(cell.relative(0, 1, 0))) {
            return null;
          }
          continue;
        }
        if (!RubbleGuard.rock(cell.type()) || XpProvenance.wasPlaced(cell) || unsteady(cell) || !columnSteady(cell)) {
          return null;
        }
        if (cell.x() != ceiling.x() || cell.z() != ceiling.z()) {
          slab.add(cell);
        }
      }
    }
    return slab;
  }

  private boolean columnSteady(BlockRef cell) {
    for (int up = 1; up <= getConfig().columnScan; up++) {
      BlockRef block = cell.relative(0, up, 0);
      if (block.isAir()) {
        return true;
      }
      if (unsteady(block)) {
        return false;
      }
    }
    return true;
  }

  private static boolean unsteady(BlockRef block) {
    String path = block.type().path();
    return block.isLiquid() || FALLING.contains(path) || path.endsWith("_concrete_powder")
        || "true".equals(block.state().property("waterlogged"));
  }

  /** Moves anyone standing in a slab cell down to the open floor, then lets the stone back. */
  private void close(PlayerRef owner, TemporaryTerrain.Lease lease) {
    if (!lease.live()) {
      return;
    }
    for (BlockRef cell : lease.cells()) {
      Box box = new Box(cell.x(), cell.y(), cell.z(), cell.x() + 1D, cell.y() + 1D, cell.z() + 1D);
      for (EntityRef entity : cell.world().entitiesIn(box.expand(2D), (EntityRef found) -> found instanceof LivingRef)) {
        if (entity.boundingBox().overlaps(box)) {
          lower(owner, entity, cell);
        }
      }
    }
    lease.release();
  }

  private void lower(PlayerRef owner, EntityRef entity, BlockRef cell) {
    Loc at = entity.location();
    WorldRef world = cell.world();
    for (int down = 1; down <= getConfig().columnScan; down++) {
      int y = cell.y() - down;
      if (world.blockAt(at.blockX(), y, at.blockZ()).isPassable() && world.blockAt(at.blockX(), y + 1, at.blockZ()).isPassable()
          && !world.blockAt(at.blockX(), y - 1, at.blockZ()).isPassable()) {
        Loc floor = new Loc(world, at.x(), y, at.z(), at.yaw(), at.pitch());
        if (entity instanceof PlayerRef player) {
          Loc admitted = RiftBlink.admitPredicted(this, player, at, floor);
          floor = admitted == null ? floor : admitted;
        }
        entity.teleport(floor, TeleportCause.PLUGIN);
        return;
      }
    }
  }

  @ConfigDescription("A parry under natural rock drops a slab of the ceiling on the attacker, burying a mob, then puts it back.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the dropped slab at levels 1, 2 and 3, in blocks.", impact = "Higher values drop more of the ceiling.")
    int[] sizeByLevel = {2, 2, 3};
    @ConfigDoc(value = "Damage the slab deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks a mob stays buried, and the slab stays down, at levels 1, 2 and 3.", impact = "Higher values hold mobs longer.")
    int[] buryTicksByLevel = {40, 50, 60};
    @ConfigDoc(value = "Blocks a buried mob sinks into the floor.", impact = "Higher values bury mobs deeper; near its height only the head shows.")
    double buryDepth = 1.4D;
    @ConfigDoc(value = "Blocks above the attacker's head the ceiling may be.", impact = "Higher values work in taller caves.")
    int reach = 4;
    @ConfigDoc(value = "Blocks checked above the slab for loose or wet rock, and below it for a floor when lowering.", impact = "Higher values look further.")
    int columnScan = 8;
    @ConfigDoc(value = "Extra ticks the stone may stay down if the restore is late.", impact = "Higher values only matter on a lagging server.")
    int restoreGraceTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
