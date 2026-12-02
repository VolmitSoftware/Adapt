package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;

/**
 * Nether leading Excavation, first ability: a wither skull you throw that hits the ground blasts out a pocket of soft
 * ground and netherrack, and the drops go to your inventory.
 */
public final class BlastingSkull extends PairAbility<BlastingSkull.Config> {
  private static final Id NETHERRACK = Id.minecraft("netherrack");

  public BlastingSkull(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_shovel"));
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      if (impact.block() != null && getActiveLevel(impact.thrower()) > 0) {
        fire(impact.thrower(), null, impact.block().center(), false, impact);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().depthByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null || e.hitBlock() == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, e.hitBlock().center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    NetherSkullToss.Impact impact = context(NetherSkullToss.Impact.class);
    if (impact != null && impact.block() != null) {
      int taken = SkullBlocks.wave(this, use.player(), pocket(impact.block(), NetherKit.struckFace(impact.velocity()),
              byLevel(getConfig().depthByLevel, use.level())),
          (Id type) -> NETHERRACK.equals(type) || ExcavationSoftFall.isSoftGround(type), Id.minecraft("diamond_shovel"), false);
      return taken > 0 ? Outcome.INSTANT : Outcome.MISSED;
    }
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || e.hitBlock() == null) {
      return Outcome.MISSED;
    }
    List<BlockRef> pocket = pocket(e.hitBlock(), e.hitFace(), byLevel(getConfig().depthByLevel, use.level()));
    int broken = SkullBlocks.dig(this, use.player(), pocket,
        (Id type) -> NETHERRACK.equals(type) || ExcavationSoftFall.isSoftGround(type), Id.minecraft("diamond_shovel"), false);
    if (broken <= 0) {
      return Outcome.MISSED;
    }
    fx(e.hitBlock().center(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .burst(Particles.SMOKE, 12, 1D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.5F, 1.3F);
    return Outcome.INSTANT;
  }

  /** The 3 by 3 cells around {@code hit} across its face, {@code depth} deep into the ground. */
  static List<BlockRef> pocket(BlockRef hit, BlockFace face, int depth) {
    BlockFace into = face == null || face == BlockFace.SELF ? BlockFace.DOWN : face.opposite();
    List<BlockRef> cells = new ArrayList<>(9 * depth);
    for (int d = 0; d < depth; d++) {
      for (int a = -1; a <= 1; a++) {
        for (int b = -1; b <= 1; b++) {
          int dx = into.dx() != 0 ? into.dx() * d : a;
          int dy = into.dy() != 0 ? into.dy() * d : b;
          int dz = into.dz() != 0 ? into.dz() * d : (into.dy() != 0 ? b : a);
          cells.add(hit.relative(dx, dy, dz));
        }
      }
    }
    return cells;
  }

  @ConfigDescription("Thrown wither skulls blast a pocket of soft ground and netherrack into your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Depth of the 3 by 3 pocket in blocks, at levels 1, 2 and 3.", impact = "Higher values dig deeper.")
    int[] depthByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
