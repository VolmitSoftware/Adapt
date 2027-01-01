package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Skyrunner;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.adaptation.stealth.LoseTarget;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerJumpEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Blocking leading Agility, first ability: parry a melee blow and jump within a moment to vault over the attacker and
 * land at its back. Your next melee hit on it within a few seconds is a critical hit with bonus damage, and the vault
 * hands back a Skyrunner mid-air charge.
 */
public final class Overvault extends ShieldAbility<Overvault.Config> {
  private static final Id TAKEOFF = Id.minecraft("entity.breeze.jump");
  private static final Set<Overvault> LIVE = ConcurrentHashMap.newKeySet();
  private static final long MILLIS_PER_TICK = 50L;
  private static final double GRAVITY = 0.08D;
  private static final double VERTICAL_DRAG = 0.98D;
  private static final double AIR_DRAG = 0.91D;
  private static final int MAX_ARC_TICKS = 40;
  private static final double MAX_LIFT = 1.5D;
  private static final int LIFT_SEARCH_STEPS = 30;

  private final Map<UUID, Parry> parries = playerState();
  private final Map<UUID, Crit> crits = playerState();

  public Overvault(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"), Hook.PARRY);
    LIVE.add(this);
  }

  @Override
  public void unregister() {
    LIVE.remove(this);
    for (Crit crit : crits.values()) {
      crit.glint().end();
    }
    super.unregister();
  }

  /** Whether a parry of the player's opened a vault window that a jump now would spend. */
  public static boolean claims(PlayerRef p) {
    for (Overvault vault : LIVE) {
      Parry parry = vault.parries.get(p.uuid());
      if (parry != null && vault.within(parry.tick(), vault.getConfig().jumpWindowMillis)) {
        return true;
      }
    }
    return false;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().critBonusByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().critWindowMillis, 1), 2);
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && attacker.isValid() && readyToFire(defender)) {
      parries.put(defender.uuid(), new Parry(attacker, AdaptApi.clock().tick()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void jump(PlayerJumpEvent e) {
    PlayerRef p = e.player();
    Parry parry = parries.remove(p.uuid());
    if (parry == null || e.isCancelled() || !within(parry.tick(), getConfig().jumpWindowMillis) || getActiveLevel(p) <= 0) {
      return;
    }
    LivingRef attacker = parry.attacker();
    if (attacker.isValid() && !attacker.isDead() && vaultable(attacker)) {
      fire(p, attacker, null, false, e);
    }
  }

  private boolean vaultable(LivingRef attacker) {
    return !TargetRules.isBoss(attacker) && attacker.height() <= getConfig().maxVaultHeight;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef attacker = use.target();
    if (attacker == null) {
      return Outcome.MISSED;
    }
    Loc origin = p.location();
    Vec3 start = origin.position();
    Vec3 over = attacker.location().position().subtract(start).withY(0D);
    if (over.lengthSquared() < 1.0E-6D) {
      return Outcome.MISSED;
    }
    Vec3 dir = over.normalize();
    Vec3 landing = ground(p.world(), attacker.location().position().add(dir.multiply(getConfig().landBehind)));
    if (landing == null) {
      return Outcome.MISSED;
    }
    double rise = attacker.location().y() + attacker.height() + getConfig().clearance - start.y();
    double lift = liftFor(Math.max(rise, landing.y() - start.y() + getConfig().clearance));
    int ticks = airTicks(lift, landing.y() - start.y());
    Vec3 flat = landing.subtract(start).withY(0D);
    double speed = flat.length() * (1D - AIR_DRAG) / (1D - Math.pow(AIR_DRAG, ticks));
    if (!clearArc(p.world(), start, dir, speed, lift, ticks, p.height())) {
      return Outcome.MISSED;
    }
    Loc arrival = RiftBlink.admitPredicted(this, p, origin, Loc.of(origin.world(), landing));
    if (arrival == null) {
      return Outcome.MISSED;
    }
    p.setVelocity(dir.multiply(speed).withY(lift));
    follow(p, attacker, arrival, ticks);
    ready(p, attacker, use.level());
    GuardFx.cue(this, p, BlockingDeclarations.CUE_OVERVAULT, FxArgs.builder().integer("ticks", ticks)
            .vector("direction", dir).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> fallback
            .particle(Particles.CLOUD, 5, 0D, 0.2D, 0D, 0.25D, 0.02D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.5F, TAKEOFF, 0.5F, 1.0F));
    return Outcome.QUIET;
  }

  /** Drops the attacker's aim while the arc runs, lands the player facing its back and hands back a Skyrunner charge. */
  private void follow(PlayerRef p, LivingRef attacker, Loc arrival, int ticks) {
    AtomicInteger age = new AtomicInteger();
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    int lose = Math.max(0, getConfig().loseTargetTicks);
    int last = Math.max(ticks, lose);
    task.set(AdaptApi.scheduler().repeatEntity(p, () -> {
      int now = age.getAndIncrement();
      if (now <= lose && attacker instanceof MobRef mob && mob.isValid() && mob.target() != null
          && mob.target().uuid().equals(p.uuid())) {
        LoseTarget.drop(mob);
      }
      if (now == getConfig().skyrunnerDelayTicks) {
        Skyrunner skyrunner = PairAbility.owned(Skyrunner.ID, Skyrunner.class);
        if (skyrunner != null && skyrunner.isEnabled()) {
          skyrunner.grantCharge(p);
        }
      }
      if (now == ticks) {
        land(p, attacker, arrival);
      }
      TaskHandle handle = task.get();
      if (now >= last && handle != null) {
        handle.cancel();
      }
    }, 0L, 1L, () -> {
    }));
  }

  private void land(PlayerRef p, LivingRef attacker, Loc arrival) {
    if (!p.isOnline() || p.isDead()) {
      return;
    }
    GuardFx.cue(this, arrival, BlockingDeclarations.CUE_OVERVAULT_LAND, FxArgs.EMPTY, FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .dustRing(SkillMaterial.AGILITY_LEATHER, 0.5D, 8, 0.8F)
            .sound(Sounds.BLOCK_WOOL_FALL, 0.6F, 1.0F));
    Vec3 back = attacker.location().position().subtract(p.location().position()).withY(0D);
    if (p.isOnGround() && attacker.isValid() && back.lengthSquared() > 1.0E-6D) {
      float yaw = (float) Math.toDegrees(Math.atan2(-back.x(), back.z()));
      p.teleport(p.location().withRotation(yaw, p.location().pitch()), TeleportCause.PLUGIN);
    }
  }

  /** Arms the crit on the vaulted attacker and shows its glint on the weapon until it is spent or runs out. */
  private void ready(PlayerRef p, LivingRef attacker, int level) {
    Crit old = crits.remove(p.uuid());
    if (old != null) {
      old.glint().end();
    }
    FxAttach glint = Fx.attach(this, p, new FxCue(BlockingDeclarations.CUE_OVERVAULT_READY, FxArgs.EMPTY),
        FxKind.AESTHETIC, p);
    Crit crit = new Crit(attacker.uuid(), AdaptApi.clock().tick(), byLevel(getConfig().critBonusByLevel, level), glint);
    crits.put(p.uuid(), crit);
    long ticks = Math.max(1L, getConfig().critWindowMillis / MILLIS_PER_TICK);
    AdaptApi.scheduler().runEntity(p, () -> {
      if (crits.remove(p.uuid(), crit)) {
        crit.glint().end();
      }
    }, ticks + 1L);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void strike(EntityDamageByEntityEvent e) {
    if (crits.isEmpty() || AbilityDamage.dealing() || e.isCancelled() || e.cause() != DamageCause.ENTITY_ATTACK
        || !(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target)) {
      return;
    }
    Crit crit = crits.get(p.uuid());
    if (crit == null || !crit.target().equals(target.uuid()) || getActiveLevel(p) <= 0
        || !within(crit.tick(), getConfig().critWindowMillis) || !canDamageTarget(p, target)
        || !crits.remove(p.uuid(), crit)) {
      return;
    }
    crit.glint().end();
    e.setDamage(e.damage() * (1D + crit.bonus()));
    CritMarks.mark(e);
    fx(FxAnchors.contact(target, p.location()), FxPriority.COMBAT, FxKind.AESTHETIC, p)
        .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.2D, 0.1D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.9F, 1.0F);
  }

  private boolean within(long tick, long millis) {
    return (AdaptApi.clock().tick() - tick) * MILLIS_PER_TICK <= millis;
  }

  /** The standing spot over solid ground at {@code at}, from a step up to a short drop, or null. */
  private @Nullable Vec3 ground(WorldRef world, Vec3 at) {
    int x = (int) Math.floor(at.x());
    int z = (int) Math.floor(at.z());
    int base = (int) Math.floor(at.y());
    for (int dy = 1; dy >= -getConfig().landingDropBlocks; dy--) {
      int feet = base + dy;
      BlockRef floor = world.blockAt(x, feet - 1, z);
      if (floor.isSolid() && !floor.isLiquid() && !getConfig().unsafeGround.contains(floor.type().toString())
          && open(world.blockAt(x, feet, z)) && open(world.blockAt(x, feet + 1, z))) {
        return new Vec3(at.x(), feet, at.z());
      }
    }
    return null;
  }

  private static boolean open(BlockRef block) {
    return block.isPassable() && !block.isLiquid();
  }

  /** Whether every tick of the arc has room for the player's body: one path check per vault. */
  private static boolean clearArc(WorldRef world, Vec3 start, Vec3 dir, double speed, double lift, int ticks, double height) {
    double along = 0D;
    double up = 0D;
    double sideways = speed;
    double vertical = lift;
    for (int tick = 0; tick < ticks; tick++) {
      along += sideways;
      up += vertical;
      sideways *= AIR_DRAG;
      vertical = (vertical - GRAVITY) * VERTICAL_DRAG;
      Vec3 at = start.add(dir.multiply(along)).add(0D, Math.max(0D, up), 0D);
      for (double y = 0D; y < height; y += 1D) {
        if (!open(world.blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() + y), (int) Math.floor(at.z())))) {
          return false;
        }
      }
      if (!open(world.blockAt((int) Math.floor(at.x()), (int) Math.floor(at.y() + height), (int) Math.floor(at.z())))) {
        return false;
      }
    }
    return true;
  }

  /** The least upward launch speed whose arc peaks {@code rise} blocks up, under vanilla gravity and drag. */
  static double liftFor(double rise) {
    double low = 0D;
    double high = MAX_LIFT;
    for (int i = 0; i < LIFT_SEARCH_STEPS; i++) {
      double middle = (low + high) * 0.5D;
      if (peak(middle) < rise) {
        low = middle;
      } else {
        high = middle;
      }
    }
    return high;
  }

  private static double peak(double lift) {
    double y = 0D;
    double best = 0D;
    double vertical = lift;
    for (int tick = 0; tick < MAX_ARC_TICKS && vertical > 0D; tick++) {
      y += vertical;
      best = Math.max(best, y);
      vertical = (vertical - GRAVITY) * VERTICAL_DRAG;
    }
    return best;
  }

  /** Ticks until an arc launched at {@code lift} comes back down to {@code drop} blocks from its start. */
  static int airTicks(double lift, double drop) {
    double y = 0D;
    double vertical = lift;
    for (int tick = 1; tick <= MAX_ARC_TICKS; tick++) {
      y += vertical;
      vertical = (vertical - GRAVITY) * VERTICAL_DRAG;
      if (vertical < 0D && y <= drop) {
        return tick;
      }
    }
    return MAX_ARC_TICKS;
  }

  private record Parry(LivingRef attacker, long tick) {
  }

  private record Crit(UUID target, long tick, double bonus, FxAttach glint) {
  }

  @ConfigDescription("Parry a melee hit and jump to vault over the attacker, land at its back and crit it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after a parry that a jump still vaults, in milliseconds.", impact = "Higher values give more time to jump.")
    long jumpWindowMillis = 600L;
    @ConfigDoc(value = "Tallest attacker you can vault over, in blocks.", impact = "Higher values vault over larger creatures.")
    double maxVaultHeight = 3D;
    @ConfigDoc(value = "How far past the attacker's centre you land, in blocks.", impact = "Higher values land farther behind it.")
    double landBehind = 1.5D;
    @ConfigDoc(value = "How far your feet clear the attacker's head at the top of the arc, in blocks.", impact = "Higher values vault higher and take longer.")
    double clearance = 0.4D;
    @ConfigDoc(value = "Deepest drop to the landing ground behind the attacker, in blocks.", impact = "Higher values vault down onto lower ground.")
    int landingDropBlocks = 2;
    @ConfigDoc(value = "Ground blocks you never land on.", impact = "Add blocks that should refuse a vault.")
    List<String> unsafeGround = new ArrayList<>(List.of("minecraft:cactus", "minecraft:magma_block", "minecraft:campfire",
        "minecraft:soul_campfire", "minecraft:sweet_berry_bush", "minecraft:powder_snow"));
    @ConfigDoc(value = "Bonus damage of the crit after a vault at levels 1, 2 and 3, as a share of the hit.", impact = "Higher values hit harder.")
    double[] critBonusByLevel = {0.4D, 0.6D, 0.8D};
    @ConfigDoc(value = "Time after the vault that your next hit on the attacker crits, in milliseconds.", impact = "Higher values give more time to strike.")
    long critWindowMillis = 2_500L;
    @ConfigDoc(value = "Ticks a vaulted mob loses track of you.", impact = "Higher values keep mobs confused longer.")
    int loseTargetTicks = 20;
    @ConfigDoc(value = "Ticks into the arc that the Skyrunner charge comes back, once you are off the ground.", impact = "Lower values return it sooner.")
    int skyrunnerDelayTicks = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{7_000L, 6_000L, 5_000L};
    }
  }
}
