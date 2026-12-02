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
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeAutosmelt;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Nether leading Pickaxe, second ability: a wither skull you throw breaks the stone and netherrack around where it
 * hits into your inventory, ore smelted as Autosmelt does.
 */
public final class SkullBlast extends PairAbility<SkullBlast.Config> {
  private static final Set<Id> STONE = Set.of(Id.minecraft("stone"), Id.minecraft("cobblestone"), Id.minecraft("deepslate"),
      Id.minecraft("cobbled_deepslate"), Id.minecraft("tuff"), Id.minecraft("andesite"), Id.minecraft("diorite"),
      Id.minecraft("granite"), Id.minecraft("calcite"));

  public SkullBlast(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_pickaxe"));
    NetherSkullToss.onImpact(getClass().getName(), (NetherSkullToss.Impact impact) -> {
      if (impact.block() != null && getActiveLevel(impact.thrower()) > 0) {
        fire(impact.thrower(), null, impact.block().center(), false, impact);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().radiusByLevel, level), 1);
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
      int taken = SkullBlocks.wave(this, use.player(), ball(impact.block(), byLevel(getConfig().radiusByLevel, use.level())),
          SkullBlast::rock, Id.minecraft("diamond_pickaxe"), true);
      return taken > 0 ? Outcome.INSTANT : Outcome.MISSED;
    }
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || e.hitBlock() == null) {
      return Outcome.MISSED;
    }
    int broken = SkullBlocks.dig(this, use.player(), ball(e.hitBlock(), byLevel(getConfig().radiusByLevel, use.level())),
        SkullBlast::rock, Id.minecraft("diamond_pickaxe"), true);
    if (broken <= 0) {
      return Outcome.MISSED;
    }
    fx(e.hitBlock().center(), FxPriority.COMBAT, FxKind.AESTHETIC, use.player())
        .burst(Particles.SMOKE, 14, 1.2D)
        .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.5F, 1.1F);
    return Outcome.INSTANT;
  }

  static boolean rock(Id type) {
    return STONE.contains(type) || NetherKit.NETHER_STONE.contains(type) || PickaxeAutosmelt.getIngotFor(type) != null;
  }

  static List<BlockRef> ball(BlockRef center, int radius) {
    List<BlockRef> cells = new ArrayList<>();
    for (int dx = -radius; dx <= radius; dx++) {
      for (int dy = -radius; dy <= radius; dy++) {
        for (int dz = -radius; dz <= radius; dz++) {
          if ((dx * dx) + (dy * dy) + (dz * dz) <= (radius * radius) + radius) {
            cells.add(center.relative(dx, dy, dz));
          }
        }
      }
    }
    return cells;
  }

  @ConfigDescription("Thrown wither skulls break the stone and netherrack they hit into your inventory, ore smelted.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the blast in blocks, at levels 1, 2 and 3.", impact = "Higher values break more stone per skull.")
    int[] radiusByLevel = {1, 2, 3};

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
