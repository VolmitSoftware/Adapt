package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.event.block.BlockPlaceEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Brewing leading Architect, first ability: your splash brew breaking on a block you placed seeps through the
 * connected blocks you placed, each one giving its effects to what stands at it.
 */
public final class SeepingSplash extends PairAbility<SeepingSplash.Config> {
  private static final BlockFace[] SIDES = {BlockFace.UP, BlockFace.DOWN, BlockFace.NORTH, BlockFace.SOUTH,
      BlockFace.EAST, BlockFace.WEST};
  private static final double REACH = 1.5D;
  private static final double SPLASH_RADIUS = 4D;
  private final PlacedBlocks placed = new PlacedBlocks(1024);

  public SeepingSplash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("splash_potion"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level)), 1);
    statLore(v, Format.pc(byLevel(getConfig().durationByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockPlaceEvent e) {
    if (!e.isCancelled() && getActiveLevel(e.player()) > 0) {
      placed.placed(e.player().uuid(), e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    if (!e.isCancelled()) {
      placed.broken(e.block());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    placed.forget(e.player().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    BlockRef hit = e.hitBlock();
    if (hit == null || !Potions.Type.SPLASH.material().equals(e.projectile().item().type())) {
      return;
    }
    PlayerRef thrower = Brews.brewerThrew(e.projectile(), e.projectile().item());
    if (thrower == null || getActiveLevel(thrower) <= 0 || !placed.has(thrower.uuid(), hit)) {
      return;
    }
    fire(thrower, null, hit.center(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    ProjectileHitEvent e = context(ProjectileHitEvent.class);
    if (e == null || e.hitBlock() == null) {
      return Outcome.MISSED;
    }
    List<EffectInstance> effects = new ArrayList<>();
    for (EffectInstance effect : Brews.effects(e.projectile().item())) {
      effects.add(Brews.stretched(effect, byLevel(getConfig().durationByLevel, use.level())));
    }
    List<BlockRef> seeped = seep(use.player().uuid(), e.hitBlock(), byLevel(getConfig().blocksByLevel, use.level()));
    if (effects.isEmpty() || seeped.size() <= 1) {
      return Outcome.MISSED;
    }
    Vec3 impact = e.hitBlock().center().position();
    PlayerRef thrower = use.player();
    Set<UUID> dosed = new HashSet<>();
    for (EntityRef entity : e.hitBlock().world().entitiesIn(bounds(seeped),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      LivingRef living = (LivingRef) entity;
      Vec3 at = living.location().position();
      if (at.distance(impact) <= SPLASH_RADIUS || !near(seeped, at) || !dosed.add(living.uuid())) {
        continue;
      }
      Brews.dose(this, thrower, living, effects);
    }
    for (int index = 0; index < seeped.size(); index++) {
      BlockRef block = seeped.get(index);
      cue(block.center(), new FxCue(BrewingDeclarations.Cues.SEEP_STAIN, FxArgs.builder().integer("delay", index * 2).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
              .particle(Particles.WITCH, 3, 0.3D, 0.3D, 0.3D, 0D, 0D));
    }
    return Outcome.INSTANT;
  }

  private List<BlockRef> seep(UUID player, BlockRef start, int limit) {
    List<BlockRef> found = new ArrayList<>();
    Set<BlockRef> seen = new HashSet<>();
    Deque<BlockRef> queue = new ArrayDeque<>();
    queue.add(start);
    seen.add(start);
    while (!queue.isEmpty() && found.size() < limit) {
      BlockRef block = queue.poll();
      found.add(block);
      for (BlockFace side : SIDES) {
        BlockRef next = block.relative(side);
        if (seen.add(next) && placed.has(player, next)) {
          queue.add(next);
        }
      }
    }
    return found;
  }

  private static Box bounds(List<BlockRef> blocks) {
    double minX = Double.MAX_VALUE;
    double minY = Double.MAX_VALUE;
    double minZ = Double.MAX_VALUE;
    double maxX = -Double.MAX_VALUE;
    double maxY = -Double.MAX_VALUE;
    double maxZ = -Double.MAX_VALUE;
    for (BlockRef block : blocks) {
      minX = Math.min(minX, block.x());
      minY = Math.min(minY, block.y());
      minZ = Math.min(minZ, block.z());
      maxX = Math.max(maxX, block.x() + 1D);
      maxY = Math.max(maxY, block.y() + 1D);
      maxZ = Math.max(maxZ, block.z() + 1D);
    }
    return new Box(minX, minY, minZ, maxX, maxY, maxZ).expand(REACH);
  }

  private static boolean near(List<BlockRef> blocks, Vec3 at) {
    for (BlockRef block : blocks) {
      if (block.center().position().distance(at) <= REACH + 0.5D) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("Your splash brew on a block you placed seeps through the connected blocks you placed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most connected placed blocks one splash seeps through, at levels 1, 2 and 3.", impact = "Higher values cover bigger builds with one bottle.")
    int[] blocksByLevel = {8, 16, 24};
    @ConfigDoc(value = "Share of the potion's length each seeped block gives, at levels 1, 2 and 3.", impact = "Higher values make the seep as strong as the splash.")
    double[] durationByLevel = {0.5D, 0.75D, 1D};
  }
}
