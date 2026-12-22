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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.mutation.Signature;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingBash;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Agility, third ability: jump right after your raised shield blocks a hit and you charge along your
 * look behind the shield, hitting, shoving aside and slowing every creature in the path. The charge stops at walls,
 * ledges, fluids and hazards.
 */
public final class Linebreaker extends ShieldAbility<Linebreaker.Config> {
  private static final Set<Linebreaker> LIVE = ConcurrentHashMap.newKeySet();
  private static final long MILLIS_PER_TICK = 50L;
  private static final double LOOK_AHEAD = 0.5D;

  private final Map<UUID, Long> blocks = playerState();
  private final Map<UUID, Charge> charges = playerState();

  public Linebreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("goat_horn"), Hook.BLOCK);
    LIVE.add(this);
    TemperedAegis.yieldBash(getId(), Linebreaker::claims);
  }

  @Override
  public void unregister() {
    TemperedAegis.yieldBash(getId(), null);
    LIVE.remove(this);
    for (Charge charge : charges.values()) {
      charge.cancel();
    }
    super.unregister();
  }

  /** Whether a block of the player's opened a charge window, or a charge runs: Tempered Aegis leaves the jump alone. */
  public static boolean claims(PlayerRef p) {
    for (Linebreaker line : LIVE) {
      Long blocked = line.blocks.get(p.uuid());
      if (line.charges.containsKey(p.uuid()) || (blocked != null && line.open(blocked))) {
        return true;
      }
    }
    return false;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().chargeBlocksByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    blocks.put(defender.uuid(), AdaptApi.clock().tick());
  }

  private boolean open(long tick) {
    return (AdaptApi.clock().tick() - tick) * MILLIS_PER_TICK <= getConfig().jumpWindowMillis;
  }

  /** Runs before Overvault's handler, which spends the parry window this one yields to. */
  @Handle(priority = EventPriority.HIGH)
  public void jump(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    Long blocked = blocks.get(p.uuid());
    if (blocked == null || e.isCancelled() || charges.containsKey(p.uuid())) {
      return;
    }
    if (!open(blocked)) {
      blocks.remove(p.uuid());
      return;
    }
    if (!p.isBlocking() || !BlockingShields.held(this, p) || Overvault.claims(p) || getActiveLevel(p) <= 0) {
      return;
    }
    Vec3 dir = GuardFx.level(p);
    LivingRef first = firstInLine(p, dir, byLevel(getConfig().chargeBlocksByLevel, getActiveLevel(p)));
    if (first != null) {
      fire(p, first, null, false, e);
    }
  }

  private @Nullable LivingRef firstInLine(PlayerRef p, Vec3 dir, double reach) {
    Vec3 start = p.location().position();
    for (double along = 0D; along <= reach; along += getConfig().sweepWidth * 0.5D) {
      for (LivingRef target : swept(p, start.add(dir.multiply(along)))) {
        return target;
      }
    }
    return null;
  }

  /** The creatures the charge may strike in one sweep box centred on {@code at}. */
  private List<LivingRef> swept(PlayerRef p, Vec3 at) {
    double half = getConfig().sweepWidth * 0.5D;
    double tall = getConfig().sweepHeight * 0.5D;
    List<LivingRef> found = new ArrayList<>();
    for (EntityRef entity : p.world().entitiesIn(Box.around(at.add(0D, tall, 0D), half, tall, half),
        (EntityRef candidate) -> candidate instanceof LivingRef && !candidate.uuid().equals(p.uuid()))) {
      LivingRef target = (LivingRef) entity;
      if (!target.isDead() && target.isValid() && strikable(p, target)) {
        found.add(target);
      }
    }
    return found;
  }

  private boolean strikable(PlayerRef p, LivingRef target) {
    return TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Vec3 dir = GuardFx.level(p);
    Loc origin = p.location();
    double reach = byLevel(getConfig().chargeBlocksByLevel, use.level());
    double step = reach / Math.max(1, getConfig().chargeTicks);
    double travel = 0D;
    while (travel + step <= reach + 1.0E-6D && !stops(p.world(), origin.position().add(dir.multiply(travel + step + LOOK_AHEAD)))) {
      travel += step;
    }
    if (travel < getConfig().minChargeBlocks
        || RiftBlink.admitPredicted(this, p, origin, origin.add(dir.multiply(travel))) == null) {
      return Outcome.MISSED;
    }
    blocks.remove(p.uuid());
    Set<UUID> struck = new HashSet<>();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    int level = use.level();
    double limit = travel;
    Charge charge = new Charge(task);
    charges.put(p.uuid(), charge);
    GuardFx.cue(this, p, BlockingDeclarations.CUE_LINEBREAKER, FxArgs.builder()
            .integer("ticks", getConfig().chargeTicks).vector("direction", dir)
            .id("floor", p.world().blockAt(origin.add(0D, -1D, 0D)).type()).build(), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.CLOUD, 6, 0D, 0.1D, 0D, 0.3D, 0.02D)
            .sound(Sounds.ITEM_ARMOR_EQUIP_IRON, 0.7F, 0.9F));
    double[] done = {0D};
    task.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      Vec3 next = origin.position().add(dir.multiply(Math.min(limit, done[0] + step)));
      boolean over = !p.isValid() || p.isDead() || !p.isBlocking() || done[0] + step > limit + 1.0E-6D
          || stops(p.world(), next.add(dir.multiply(LOOK_AHEAD)));
      if (!over) {
        done[0] += step;
        p.setVelocity(dir.multiply(step).withY(getConfig().chargeDrop));
        for (LivingRef target : swept(p, next)) {
          if (struck.size() >= getConfig().maxTargets) {
            break;
          }
          if (struck.add(target.uuid())) {
            strike(p, target, dir, next, level, struck.size());
          }
        }
      }
      if (over) {
        p.setVelocity(new Vec3(0D, Math.min(0D, p.velocity().y()), 0D));
        charges.remove(p.uuid(), charge);
        charge.cancel();
      }
    }, 1L, 1L, () -> charges.remove(p.uuid(), charge)));
    return Outcome.QUIET;
  }

  private void strike(PlayerRef p, LivingRef target, Vec3 dir, Vec3 line, int level, int count) {
    AbilityDamage.deal(target, byLevel(getConfig().damageByLevel, level), p);
    Vec3 offset = target.location().position().subtract(line).withY(0D);
    Vec3 side = new Vec3(-dir.z(), 0D, dir.x());
    Vec3 aside = side.multiply(offset.dot(side) < 0D ? -1D : 1D);
    boolean player = target instanceof PlayerRef;
    BlockingBash.impact(target, Loc.of(target.world(), target.location().position().subtract(aside)), aside,
        getConfig().shoveBlocks * getConfig().shoveSpeedPerBlock, getConfig().shoveLift,
        player ? getConfig().playerSlowTicks : getConfig().slowTicks,
        player ? getConfig().playerSlowAmplifier : getConfig().slowAmplifier);
    BlockingShields.wear(this, p, getConfig().durabilityPerTarget);
    if (count <= Signature.ACCENT_CAP) {
      GuardFx.cue(this, target, BlockingDeclarations.CUE_LINEBREAKER_HIT, FxArgs.builder().vector("direction", aside)
              .build(), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
              .dustBurst(SkillMaterial.BLOCKING_SLATE, 4, 0.3D, 0.8F)
              .chord(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.0F, Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.6F, 1.0F));
    }
  }

  /** Shots from the front glance off the shield while the charge runs. */
  @Handle(priority = EventPriority.HIGH)
  public void shot(EntityDamageByEntityEvent e) {
    if (!charges.isEmpty() && e.cause() == DamageCause.PROJECTILE && e.entity() instanceof PlayerRef p
        && charges.containsKey(p.uuid()) && BlockingShields.inFront(p, e.damager())) {
      e.setCancelled(true);
    }
  }

  /** Whether the charge must end before {@code at}: a wall, a hazard, fluid, or a drop deeper than the limit. */
  private boolean stops(WorldRef world, Vec3 at) {
    BlockRef feet = world.blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y()), (int) Math.floor(at.z()));
    BlockRef head = feet.relative(0, 1, 0);
    if (!feet.isPassable() || !head.isPassable() || hazard(feet) || hazard(head)) {
      return true;
    }
    for (int down = 1; down <= getConfig().maxDropBlocks + 1; down++) {
      BlockRef below = feet.relative(0, -down, 0);
      if (hazard(below)) {
        return true;
      }
      if (below.isSolid()) {
        return false;
      }
    }
    return true;
  }

  private boolean hazard(BlockRef block) {
    return block.isLiquid() || getConfig().stopBlocks.contains(block.type().toString());
  }

  private record Charge(AtomicReference<TaskHandle> handle) {
    void cancel() {
      TaskHandle running = handle.get();
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Jump right after a blocked hit to charge behind the shield through the creatures in front of you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after a blocked hit that a jump still charges, in milliseconds.", impact = "Higher values give more time to jump.")
    long jumpWindowMillis = 600L;
    @ConfigDoc(value = "Length of the charge at levels 1, 2 and 3, in blocks.", impact = "Higher values reach creatures farther away.")
    double[] chargeBlocksByLevel = {5D, 7D, 9D};
    @ConfigDoc(value = "Ticks the full charge takes.", impact = "Lower values charge faster.")
    int chargeTicks = 10;
    @ConfigDoc(value = "Shortest clear run that still charges, in blocks.", impact = "Higher values refuse charges into nearby walls.")
    double minChargeBlocks = 1D;
    @ConfigDoc(value = "Damage to each creature in the path at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Most creatures one charge strikes.", impact = "Higher values plough through bigger crowds.")
    int maxTargets = 6;
    @ConfigDoc(value = "Shield durability spent on each creature struck.", impact = "Higher values wear the shield faster.")
    int durabilityPerTarget = 2;
    @ConfigDoc(value = "Deepest drop ahead the charge carries on over, in blocks.", impact = "Higher values charge down taller steps.")
    int maxDropBlocks = 2;
    @ConfigDoc(value = "Width of the swept path, in blocks.", impact = "Higher values strike creatures farther to the side.")
    double sweepWidth = 1.2D;
    @ConfigDoc(value = "Height of the swept path, in blocks.", impact = "Higher values strike taller creatures higher up.")
    double sweepHeight = 2D;
    @ConfigDoc(value = "Downward speed held through the charge, so it stays low to the ground.", impact = "Lower values press harder to the ground.")
    double chargeDrop = -0.08D;
    @ConfigDoc(value = "How far each struck creature is shoved aside, in blocks.", impact = "Higher values clear the path wider.")
    double shoveBlocks = 2D;
    @ConfigDoc(value = "Shove speed per block of shove, as Bulwark Bash pushes.", impact = "Higher values shove harder.")
    double shoveSpeedPerBlock = 0.45D;
    @ConfigDoc(value = "Upward push of the shove.", impact = "Higher values tip creatures off their feet.")
    double shoveLift = 0.2D;
    @ConfigDoc(value = "Ticks of Slowness on a struck creature.", impact = "Higher values hold creatures back longer.")
    int slowTicks = 30;
    @ConfigDoc(value = "Slowness amplifier on a struck creature; 1 is Slowness II.", impact = "Higher values slow creatures more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Ticks of Slowness on a struck player.", impact = "Higher values hold players back longer.")
    int playerSlowTicks = 20;
    @ConfigDoc(value = "Slowness amplifier on a struck player; 0 is Slowness I.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 0;
    @ConfigDoc(value = "Blocks the charge stops before, besides any fluid.", impact = "Add blocks the charge should never run into.")
    List<String> stopBlocks = new ArrayList<>(List.of("minecraft:fire", "minecraft:soul_fire", "minecraft:powder_snow",
        "minecraft:cactus", "minecraft:magma_block", "minecraft:sweet_berry_bush"));

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
