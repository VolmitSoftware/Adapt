package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.xp.XpProvenance;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.TemporaryTerrain;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockFertilizeEvent;
import art.arcane.adapt.platform.event.block.BlockGrowEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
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
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ranged leading Herbalism, first ability: every arrow hit on a creature standing on natural ground wraps its legs in a
 * berry bush that holds it and scratches it. A creature is bound once per lockout; a player is only slowed.
 */
public final class BrambleArrow extends PairAbility<BrambleArrow.Config> {
  private static final Id BUSH = Id.minecraft("sweet_berry_bush");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final String SLOT = "bramble";
  private static final TemporaryTerrain.Rules RULES = new TemporaryTerrain.Rules(false, true, 0, false, true, null);
  private static final long TICK_MILLIS = 50L;
  private final TemporaryTerrain terrain = new TemporaryTerrain(this, "ranged-herbalism-bramble-arrow");
  private final Map<UUID, Long> mobLocks = new ConcurrentHashMap<>();
  private final Map<UUID, Long> playerLocks = new ConcurrentHashMap<>();

  public BrambleArrow(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sweet_berries"));
  }

  @Override
  protected void onRuntimeActivated() {
    terrain.start();
  }

  @Override
  public void unregister() {
    terrain.stop();
    mobLocks.clear();
    playerLocks.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    int bind = byLevel(getConfig().bindTicksByLevel, level);
    statLore(v, Format.duration(bind * TICK_MILLIS, 1), 1);
    statLore(v, Format.f(getConfig().scratchDamage * (bind / getConfig().scratchTicks), 0), 2);
    statLore(v, Format.duration(getConfig().perMobMillis, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = ArrowShots.archer(e, getConfig().projectiles);
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || !TargetRules.harmable(this, player, target) || (!(target instanceof PlayerRef) && TargetRules.isBoss(target))
        || locked(target)) {
      return;
    }
    if (target instanceof PlayerRef) {
      fire(player, target, target.location(), false, target);
      return;
    }
    BlockRef feet = target.world().blockAt(target.location());
    if (snaggable(feet)) {
      fire(player, target, feet.center(), false, feet);
    }
  }

  private boolean locked(LivingRef target) {
    boolean player = target instanceof PlayerRef;
    long lock = player ? getConfig().perPlayerMillis : getConfig().perMobMillis;
    Long last = (player ? playerLocks : mobLocks).get(target.uuid());
    return last != null && (AdaptApi.clock().tick() - last) * TICK_MILLIS < lock;
  }

  private void lock(LivingRef target) {
    long now = AdaptApi.clock().tick();
    Map<UUID, Long> locks = target instanceof PlayerRef ? playerLocks : mobLocks;
    long span = Math.max(getConfig().perMobMillis, getConfig().perPlayerMillis) / TICK_MILLIS;
    if (locks.size() > getConfig().trackedTargetLimit) {
      locks.values().removeIf((Long tick) -> now - tick > span);
    }
    locks.put(target.uuid(), now);
  }

  /** Open air or a tuft of grass, on a natural surface from the list. */
  private boolean snaggable(BlockRef feet) {
    if (feet.isLiquid() || (!feet.isAir() && !feet.isReplaceable())) {
      return false;
    }
    BlockRef below = feet.relative(BlockFace.DOWN);
    return getConfig().surfaces.contains(below.type().path()) && !XpProvenance.isPlayerPlaced(below);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || !target.isValid() || target.isDead()) {
      return Outcome.MISSED;
    }
    if (target instanceof PlayerRef) {
      target.addEffect(EffectInstance.of(SLOWNESS, getConfig().playerSlowTicks, getConfig().playerSlowAmplifier));
      lock(target);
      sprout(target.location(), player, false);
      return Outcome.QUIET;
    }
    BlockRef feet = context(BlockRef.class);
    BlockStateRef young = AdaptApi.platform().host().items().blockState(BUSH);
    if (feet == null || young == null || !snaggable(feet)) {
      return Outcome.MISSED;
    }
    int bind = byLevel(getConfig().bindTicksByLevel, use.level());
    TemporaryTerrain.Lease lease = terrain.place(player, List.of(new TemporaryTerrain.BlockChange(feet, young.with("age", "1"))),
        bind + 1, RULES);
    if (lease == null) {
      return Outcome.MISSED;
    }
    lock(target);
    AdaptAttributeService.get().applyTimed(target, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, -1D,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, bind);
    target.setVelocity(Vec3.ZERO);
    for (int tick = getConfig().scratchTicks; tick <= bind; tick += getConfig().scratchTicks) {
      boolean last = tick + getConfig().scratchTicks > bind;
      AdaptApi.scheduler().runEntity(target, () -> scratch(player, target, feet, lease, last), tick);
    }
    sprout(feet.center(), player, true);
    return Outcome.QUIET;
  }

  /** A rooted creature does not move, so vanilla bush contact never scratches it; the thorns do it here. */
  private void scratch(PlayerRef player, LivingRef target, BlockRef bush, TemporaryTerrain.Lease lease, boolean last) {
    if (!target.isValid() || target.isDead()) {
      lease.release();
      return;
    }
    if (!lease.live() || !terrain.owns(bush) || target.fireTicks() > 0 || !target.location().blockPos().equals(bush.pos())
        || !canDamageTarget(player, target)) {
      free(player, target, bush, lease);
      return;
    }
    target.damage(getConfig().scratchDamage, BUSH, player);
    if (last) {
      free(player, target, bush, lease);
    }
  }

  private void free(PlayerRef player, LivingRef target, BlockRef bush, TemporaryTerrain.Lease lease) {
    AdaptAttributeService.get().remove(target, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED);
    boolean standing = lease.live();
    lease.release();
    if (standing) {
      cue(bush.center(), FxCue.of(RangedPairCues.BRAMBLE_WITHER), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
          (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 3, 0.3D));
    }
  }

  private void sprout(Loc at, PlayerRef player, boolean bush) {
    cue(at, new FxCue(RangedPairCues.BRAMBLE_ARROW, FxArgs.builder().flag("bush", bush).build()), FxPriority.GAMEPLAY,
        FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter.burst(Particles.HAPPY_VILLAGER, 6, 0.3D));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockGrowEvent e) {
    if (terrain.owns(e.block())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BlockFertilizeEvent e) {
    if (terrain.owns(e.block())) {
      e.setCancelled(true);
    }
  }

  @ConfigDescription("Every arrow hit on a creature on natural ground wraps it in a berry bush that holds and scratches it; players are only slowed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.PROJECTILES_DOC, impact = ShotFilter.PROJECTILES_IMPACT)
    List<String> projectiles = new ArrayList<>(ShotFilter.ARROWS_AND_TRIDENTS);
    @ConfigDoc(value = "Blocks a creature must stand on, by block name.", impact = "Adding blocks lets the bush grow on more ground.")
    List<String> surfaces = new ArrayList<>(List.of("grass_block", "dirt", "coarse_dirt", "rooted_dirt", "podzol", "mycelium",
        "mud", "moss_block", "sand", "red_sand", "gravel", "clay", "stone", "granite", "diorite", "andesite", "deepslate",
        "tuff", "netherrack", "sandstone", "red_sandstone"));
    @ConfigDoc(value = "Ticks the creature is held in the bush, and the bush stands, at levels 1, 2 and 3.", impact = "Higher values hold it longer and scratch it more often.")
    int[] bindTicksByLevel = {40, 50, 60};
    @ConfigDoc(value = "Ticks between thorn scratches while bound.", impact = "Lower values scratch more often.")
    int scratchTicks = 10;
    @ConfigDoc(value = "Damage of each thorn scratch.", impact = "Higher values make the bush hurt more.")
    double scratchDamage = 1D;
    @ConfigDoc(value = "Milliseconds before the same creature can be bound again.", impact = "Higher values give a creature longer to act between binds.")
    long perMobMillis = 8_000L;
    @ConfigDoc(value = "Milliseconds before the same player can be slowed again.", impact = "Higher values slow players less often.")
    long perPlayerMillis = 10_000L;
    @ConfigDoc(value = "Ticks of slowness a struck player gets.", impact = "Higher values slow players for longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier a struck player gets; 1 is Slowness II.", impact = "Higher values slow players harder.")
    int playerSlowAmplifier = 1;
    @ConfigDoc(value = "Creatures tracked before expired lockouts are swept.", impact = "Higher values keep more history before cleanup.")
    int trackedTargetLimit = 256;
  }
}
