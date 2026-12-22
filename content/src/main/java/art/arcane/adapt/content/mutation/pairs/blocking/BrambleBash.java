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
import art.arcane.adapt.api.fx.SkillMaterial;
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
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.entity.EntityInsideBlockEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerHarvestBlockEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.UseResult;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Herbalism, second ability: every landed shield bash raises a patch of fully grown sweet berry
 * brambles around the target for a few seconds. Whatever walks in it is slowed and cut on each step; you and your
 * allies pass through freely. The brambles are temporary terrain: nothing in them can be picked, broken for drops or
 * farmed.
 */
public final class BrambleBash extends ShieldAbility<BrambleBash.Config> {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id FARMLAND = Id.minecraft("farmland");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id PLACE = Id.minecraft("block.sweet_berry_bush.place");
  private static final String GROWN = "3";
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "blocking-herbalism-bramble-bash");
  private final Map<UUID, Patch> patches = playerState();
  private final Map<UUID, Cut> cuts = new ConcurrentHashMap<>();

  public BrambleBash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"), Hook.BASH);
    requires(BlockingBulwarkBash.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    for (Patch patch : List.copyOf(patches.values())) {
      patch.lease.release();
    }
    patches.clear();
    cuts.clear();
    terrain.stop();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int size = byLevel(getConfig().sizeByLevel, level);
    statLore(v, size + "x" + size, 1);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 1), 3);
  }

  @Override
  protected void onBash(PlayerRef striker, LivingRef target, BashLanded bash) {
    fire(striker, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !target.isValid() || !TargetRules.harmable(this, p, target)) {
      return Outcome.MISSED;
    }
    int level = use.level();
    int size = byLevel(getConfig().sizeByLevel, level);
    int ticks = byLevel(getConfig().durationTicksByLevel, level);
    Patch old = patches.remove(p.uuid());
    if (old != null) {
      old.lease.release();
    }
    List<TemporaryTerrain.BlockChange> changes = plan(target.location(), size);
    if (changes.isEmpty()) {
      return Outcome.MISSED;
    }
    TemporaryTerrain.Rules rules = new TemporaryTerrain.Rules(false, true, 0, false, true, null);
    TemporaryTerrain.Lease lease = terrain.place(p, changes, ticks, rules);
    if (lease == null) {
      return Outcome.MISSED;
    }
    patches.put(p.uuid(), new Patch(p.uuid(), lease, byLevel(getConfig().damageByLevel, level)));
    GuardFx.cue(this, target, BlockingDeclarations.CUE_BRAMBLE_BASH, FxArgs.builder().integer("size", size).build(),
        FxPriority.COMBAT, p, (FxEmitter fx) -> fx
        .dustBurst(SkillMaterial.HERBALISM_LEAF, 6, size * 0.5D, 0.8F)
        .sound(PLACE, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  /** Grown brambles for a square of {@code size} around the target's feet, on open natural ground only. */
  private List<TemporaryTerrain.BlockChange> plan(Loc at, int size) {
    BlockStateRef bush = AdaptApi.platform().host().items().blockState(BUSH).with("age", GROWN);
    int half = size / 2;
    List<TemporaryTerrain.BlockChange> changes = new ArrayList<>(size * size);
    for (int dx = -half; dx <= half; dx++) {
      for (int dz = -half; dz <= half; dz++) {
        BlockRef cell = cell(at, dx, dz);
        if (cell != null) {
          changes.add(new TemporaryTerrain.BlockChange(cell, bush));
        }
      }
    }
    return changes;
  }

  /** The open cell in this column at the target's height or one below it, standing on solid ground that is not farmland. */
  private static @Nullable BlockRef cell(Loc at, int dx, int dz) {
    for (int drop = 0; drop <= 1; drop++) {
      BlockRef cell = at.world().blockAt(at.blockX() + dx, at.blockY() - drop, at.blockZ() + dz);
      BlockRef ground = cell.relative(0, -1, 0);
      if (!ground.isSolid() || FARMLAND.equals(ground.type())) {
        continue;
      }
      boolean open = !cell.isLiquid() && (cell.isAir() || cell.isReplaceable());
      if (open && cell.state().age() < 0) {
        return cell;
      }
      return null;
    }
    return null;
  }

  /** A bramble cell: vanilla's slow and cut are replaced by this ability's, and its owner and allies pass freely. */
  @Handle(priority = EventPriority.HIGH)
  public void inside(EntityInsideBlockEvent e) {
    if (!BUSH.equals(e.block().type()) || !terrain.owns(e.block())) {
      return;
    }
    Patch patch = patchAt(e.block());
    if (patch == null) {
      return;
    }
    e.setCancelled(true);
    PlayerRef owner = AdaptApi.platform().host().player(patch.owner);
    EntityRef entity = e.entity();
    if (owner == null || getActiveLevel(owner) <= 0 || !(entity instanceof LivingRef living) || living.isDead()
        || !TargetRules.harmable(this, owner, living)) {
      return;
    }
    Config c = getConfig();
    living.addEffect(EffectInstance.of(SLOWNESS, c.slowTicks, c.slowAmplifier));
    long now = AdaptApi.clock().tick();
    Loc at = living.location();
    Cut last = cuts.get(living.uuid());
    boolean moved = last == null || Math.abs(last.x - at.x()) + Math.abs(last.z - at.z()) >= c.moveThreshold;
    if (now - (last == null ? -c.cutIntervalTicks : last.tick) < c.cutIntervalTicks || !moved) {
      return;
    }
    if (cuts.size() > c.maxTracked) {
      cuts.clear();
    }
    cuts.put(living.uuid(), new Cut(now, at.x(), at.z()));
    double damage = living instanceof PlayerRef ? patch.damage * c.playerShare : patch.damage;
    AbilityDamage.deal(living, damage, owner);
    fx(at.add(0D, 0.5D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, owner)
        .dustBurst(SkillMaterial.HUNTER_BLOOD, 3, 0.25D, 0.6F)
        .sound(Id.minecraft("entity.player.hurt_sweet_berry_bush"), 0.5F, 1F);
  }

  private @Nullable Patch patchAt(BlockRef block) {
    for (Patch patch : patches.values()) {
      for (BlockRef cell : patch.lease.cells()) {
        if (cell.x() == block.x() && cell.y() == block.y() && cell.z() == block.z()
            && cell.world().uid().equals(block.world().uid())) {
          return patch;
        }
      }
    }
    return null;
  }

  @Handle(priority = EventPriority.HIGH)
  public void harvest(PlayerHarvestBlockEvent e) {
    if (terrain.owns(e.harvestedBlock())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void click(PlayerInteractEvent e) {
    if (e.action() == InteractAction.RIGHT_CLICK_BLOCK && e.hasBlock() && terrain.owns(e.clickedBlock())) {
      e.setUseBlock(UseResult.DENY);
    }
  }

  /** The owner's patch goes down with them. */
  @Handle(priority = EventPriority.MONITOR)
  public void died(EntityDeathEvent e) {
    if (e.entity() instanceof PlayerRef owner) {
      Patch patch = patches.remove(owner.uuid());
      if (patch != null) {
        patch.lease.release();
      }
    }
  }

  /** A player's patch: whose it is, the cells and the damage of one cut. */
  private record Patch(UUID owner, TemporaryTerrain.Lease lease, double damage) {
  }

  /** The tick and place a creature was last cut. */
  private record Cut(long tick, double x, double z) {
  }

  @ConfigDescription("Every landed shield bash raises a patch of fully grown berry brambles around the target that slows and cuts whatever moves in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Width of the square patch at levels 1, 2 and 3, in blocks.", impact = "Higher values catch more of a pack.")
    int[] sizeByLevel = {3, 3, 5};
    @ConfigDoc(value = "Ticks the patch stands at levels 1, 2 and 3.", impact = "Higher values hold the pack longer.")
    int[] durationTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Damage of one cut at levels 1, 2 and 3.", impact = "Higher values make the brambles deadlier.")
    double[] damageByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Share of the cut that hurts a player.", impact = "Higher values make brambles hurt players more.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Ticks between cuts on one creature.", impact = "Lower values cut more often.")
    int cutIntervalTicks = 10;
    @ConfigDoc(value = "Blocks a creature must move between cuts.", impact = "Higher values cut only a creature that keeps moving.")
    double moveThreshold = 0.003D;
    @ConfigDoc(value = "Ticks of slowness each tick in the patch refreshes.", impact = "Higher values keep the slow after leaving.")
    int slowTicks = 10;
    @ConfigDoc(value = "Slowness amplifier of the patch, 0 for Slowness I.", impact = "Higher values slow harder.")
    int slowAmplifier = 0;
    @ConfigDoc(value = "Most creatures remembered for the cut timer.", impact = "Higher values keep more cut timers.")
    int maxTracked = 256;
  }
}
