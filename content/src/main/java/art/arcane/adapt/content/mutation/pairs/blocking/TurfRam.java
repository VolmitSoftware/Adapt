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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BonusBreaks;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.rift.RiftBlink;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import art.arcane.adapt.platform.world.BlockStateRef;
import art.arcane.adapt.platform.world.WorldRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Blocking leading Excavation, second ability: sneak behind a raised shield facing soft ground with a shovel on your
 * hotbar and swap hands. A moment later you ram a tunnel through the ground, breaking it with your best hotbar shovel
 * into your inventory, and knock aside whatever stands in the line.
 */
public final class TurfRam extends PairAbility<TurfRam.Config> {
  private static final Set<TurfRam> LIVE = ConcurrentHashMap.newKeySet();
  private static final int HOTBAR = 9;
  private static final String CONCRETE_POWDER = "concrete_powder";
  private static final double MAX_DIVE = Math.toRadians(45D);

  private final Map<UUID, Drive> drives = playerState();

  public TurfRam(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("grass_block"));
    LIVE.add(this);
  }

  @Override
  public void unregister() {
    LIVE.remove(this);
    for (Drive drive : drives.values()) {
      drive.stop();
    }
    drives.clear();
    super.unregister();
  }

  /** Whether {@code p} stands in Turf Ram's pose facing soft ground, so a swap press is the ram and never Ground Swell. */
  public static boolean claims(PlayerRef p) {
    for (TurfRam ram : LIVE) {
      int level = ram.getActiveLevel(p);
      if (level > 0 && ram.usable() && ram.poised(p) && ram.plan(p, level) != null) {
        return true;
      }
    }
    return false;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().distanceByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 2);
    statLore(v, Format.duration(cooldownMillis(level), 0), 3);
  }

  private boolean poised(PlayerRef p) {
    return p.isSneaking() && p.isBlocking() && BlockingShields.held(this, p) && shovelSlot(p) >= 0;
  }

  /** The hotbar slot of the shovel with the most durability that can pay for a block, or -1. */
  private int shovelSlot(PlayerRef p) {
    PlayerInventoryRef inventory = p.inventory();
    int best = -1;
    int bestDurability = -1;
    for (int slot = 0; slot < HOTBAR; slot++) {
      ItemRef item = inventory.item(slot);
      if (item != null && !item.isEmpty() && ItemKinds.isShovel(item) && BonusBreaks.canCharge(item, 1)
          && item.maxDamage() > bestDurability) {
        best = slot;
        bestDurability = item.maxDamage();
      }
    }
    return best;
  }

  @Handle(priority = EventPriority.HIGH)
  public void swap(PlayerSwapHandItemsEvent e) {
    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (e.isCancelled() || level <= 0 || !usable() || !poised(p) || plan(p, level) == null) {
      return;
    }
    e.setCancelled(true);
    if (readyToFire(p)) {
      fire(p, null, p.location(), false, e);
    }
  }

  /** Shots from the front glance off the shield while the ram runs. */
  @Handle(priority = EventPriority.HIGH)
  public void shot(EntityDamageByEntityEvent e) {
    if (!drives.isEmpty() && e.cause() == DamageCause.PROJECTILE && e.entity() instanceof PlayerRef p
        && drives.containsKey(p.uuid()) && BlockingShields.inFront(p, e.damager())) {
      e.setCancelled(true);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    Config c = getConfig();
    Plan plan = plan(p, use.level());
    int slot = shovelSlot(p);
    if (plan == null || slot < 0 || RiftBlink.admitPredicted(this, p, p.location(), plan.exit) == null) {
      return Outcome.MISSED;
    }
    Drive previous = drives.remove(p.uuid());
    if (previous != null) {
      previous.stop();
    }
    Drive drive = new Drive(plan, slot, use.level(), p.location().position());
    drives.put(p.uuid(), drive);
    drive.task = AdaptApi.scheduler().repeatEntity(p, () -> advance(p, drive), 1L, 1L, () -> drives.remove(p.uuid(), drive));
    BlockStateRef state = AdaptApi.platform().host().items().blockState(plan.face);
    GuardFx.cue(this, p.location(), BlockingDeclarations.CUE_TURF_RAM, FxArgs.builder().vector("direction", plan.dir)
            .integer("length", plan.columns.size()).integer("windup", c.windupTicks).integer("ticks", c.driveTicks)
            .id("block", plan.face).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), 10, plan.dir.x() * 0.8D, 1D, plan.dir.z() * 0.8D, 0.35D, 0.04D)
            .sound(Sounds.BLOCK_ROOTED_DIRT_BREAK, 0.9F, 0.8F));
    HudStatus.cooldown(p, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private void advance(PlayerRef p, Drive drive) {
    Config c = getConfig();
    if (!p.isValid() || p.isDead()) {
      drive.stop();
      return;
    }
    drive.tick++;
    int t = drive.tick - c.windupTicks;
    if (t < 1) {
      return;
    }
    int count = drive.plan.columns.size();
    int due = Math.min(count, (int) Math.ceil(count * (double) t / c.driveTicks) + c.breakLead);
    while (drive.broken < due) {
      if (!breakColumn(p, drive, drive.plan.columns.get(drive.broken))) {
        drive.stop();
        p.setVelocity(new Vec3(0D, Math.min(0D, p.velocity().y()), 0D));
        return;
      }
      drive.broken++;
    }
    Vec3 dir = drive.plan.dir;
    p.setVelocity(dir.multiply(count / (double) c.driveTicks));
    sweep(p, drive, drive.origin.add(dir.multiply(count * Math.min(1D, t / (double) c.driveTicks))),
        c.sweepHalfWidth + 0.5D * (drive.plan.width - 1));
    if (t >= c.driveTicks) {
      sweep(p, drive, drive.plan.exit.position(), c.exitRadius);
      p.setVelocity(new Vec3(0D, Math.min(0D, p.velocity().y()), 0D));
      drive.stop();
    }
  }

  /** Breaks the soft cells of one column with the shovel into the inventory; false when one cannot be broken. */
  private boolean breakColumn(PlayerRef p, Drive drive, List<BlockRef> column) {
    PlayerInventoryRef inventory = p.inventory();
    for (BlockRef cell : column) {
      if (cell.isAir() || !soft(cell)) {
        continue;
      }
      ItemRef tool = inventory.item(drive.slot);
      if (tool == null || tool.isEmpty() || !ItemKinds.isShovel(tool) || !BonusBreaks.canCharge(tool, 1)
          || !canBlockBreak(p, cell.location())
          || !BonusBreaks.breakBlockWith(p, cell, tool, 1, BonusBreaks.Drops.INVENTORY)) {
        return false;
      }
      inventory.setItem(drive.slot, tool);
    }
    return true;
  }

  private void sweep(PlayerRef p, Drive drive, Vec3 at, double half) {
    Config c = getConfig();
    Box box = Box.around(at.add(0D, c.sweepHeight * 0.5D, 0D), half, c.sweepHeight * 0.5D, half);
    for (EntityRef entity : p.world().entitiesIn(box, (EntityRef candidate) -> candidate instanceof LivingRef
        && !candidate.uuid().equals(p.uuid()))) {
      LivingRef target = (LivingRef) entity;
      if (drive.struck.size() < c.maxTargets && !target.isDead() && target.isValid() && strikable(p, target)
          && drive.struck.add(target.uuid())) {
        strike(p, target, drive);
      }
    }
  }

  private void strike(PlayerRef p, LivingRef target, Drive drive) {
    Config c = getConfig();
    boolean player = target instanceof PlayerRef;
    boolean shielded = target instanceof PlayerRef defender && defender.isBlocking() && BlockingShields.inFront(defender, p);
    if (!shielded) {
      AbilityDamage.deal(target, byLevel(c.damageByLevel, drive.level), p);
    }
    Vec3 dir = drive.plan.dir;
    Vec3 side = new Vec3(-dir.z(), 0D, dir.x());
    Vec3 offset = target.location().position().subtract(p.location().position());
    EarthShove.shove(target, side.multiply(offset.dot(side) < 0D ? -1D : 1D), c.knockbackBlocks * c.knockSpeedPerBlock, c.knockLift);
    if (!player) {
      EarthShove.effect(target, EarthShove.SLOWNESS, c.slowTicks, c.slowAmplifier);
    }
    BlockStateRef state = AdaptApi.platform().host().items().blockState(drive.plan.face);
    GuardFx.cue(this, target, BlockingDeclarations.CUE_TURF_RAM, FxArgs.builder().vector("direction", side).flag("hit", true)
            .id("block", drive.plan.face).build(), FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(state), 6, 0D, 1D, 0D, 0.3D, 0.05D).sound(Sounds.ITEM_SHIELD_BLOCK, 0.8F, 0.9F));
  }

  private boolean strikable(PlayerRef p, LivingRef target) {
    return TargetRules.harmable(this, p, target) && !isProtectedFriendly(p, target)
        && (target instanceof PlayerRef || !TargetRules.claimed(target));
  }

  private boolean falls(BlockRef cell) {
    return getConfig().fallingBlocks.contains(cell.type().toString()) || cell.type().path().endsWith(CONCRETE_POWDER);
  }

  private boolean soft(BlockRef cell) {
    return getConfig().softBlocks.contains(cell.type().toString());
  }

  /** The way the ram runs: along the look, level, or dived by up to 45 degrees when looking down. */
  private static Vec3 heading(PlayerRef p) {
    Vec3 look = p.eyeLocation().direction();
    Vec3 flat = GuardFx.level(p);
    double pitch = Math.max(-MAX_DIVE, Math.min(0D, Math.asin(Math.max(-1D, Math.min(1D, look.y())))));
    return flat.multiply(Math.cos(pitch)).withY(Math.sin(pitch));
  }

  /**
   * The cells the ram would clear, column by column, or null when the pose has no soft ground to ram within a block.
   * A column ends the plan when it holds something that is not soft, fluid, fire, refused or under a falling block, and
   * a gap of open air longer than the limit cuts the plan back to the last column that held soft ground.
   */
  private @Nullable Plan plan(PlayerRef p, int level) {
    Config c = getConfig();
    WorldRef world = p.world();
    Vec3 dir = heading(p);
    Vec3 flat = new Vec3(dir.x(), 0D, dir.z());
    Vec3 side = new Vec3(-flat.z(), 0D, flat.x()).normalize();
    Vec3 start = new Vec3(p.location().blockX() + 0.5D, p.location().blockY() + 0.5D, p.location().blockZ() + 0.5D);
    int width = byLevel(c.widthByLevel, level);
    int distance = byLevel(c.distanceByLevel, level);
    Set<Long> seen = new HashSet<>();
    List<List<BlockRef>> columns = new ArrayList<>();
    int soft = 0;
    int lastSoft = -1;
    int gap = 0;
    boolean stopped = false;
    for (int i = 1; i <= distance && !stopped; i++) {
      Vec3 center = start.add(dir.multiply(i));
      Set<BlockRef> cells = new LinkedHashSet<>();
      for (int lateral = 0; lateral < width && !stopped; lateral++) {
        Vec3 at = center.add(side.multiply(lateral - (width - 1) / 2D));
        int x = (int) Math.floor(at.x() + 1.0E-6D);
        int z = (int) Math.floor(at.z() + 1.0E-6D);
        int y = (int) Math.floor(at.y() + 1.0E-6D);
        for (int row = 0; row < c.height; row++) {
          if (seen.add(key(x, y + row, z))) {
            cells.add(world.blockAt(x, y + row, z));
          }
        }
        stopped = falls(world.blockAt(x, y + c.height, z));
      }
      List<BlockRef> column = new ArrayList<>();
      for (BlockRef cell : cells) {
        if (stopped) {
          break;
        }
        if (soft(cell)) {
          column.add(cell);
          stopped = !canBlockBreak(p, cell.location());
        } else {
          stopped = cell.isLiquid() || !cell.isPassable() || c.stopBlocks.contains(cell.type().toString());
        }
      }
      if (stopped || soft + column.size() > c.maxBlocks) {
        stopped = true;
        break;
      }
      soft += column.size();
      columns.add(column);
      if (column.isEmpty()) {
        gap++;
        stopped = gap > c.maxAirGap;
      } else {
        gap = 0;
        lastSoft = columns.size() - 1;
      }
    }
    if (lastSoft < 0 || columns.get(0).isEmpty()) {
      return null;
    }
    List<List<BlockRef>> kept = stopped ? new ArrayList<>(columns.subList(0, lastSoft + 1)) : columns;
    Vec3 end = start.add(dir.multiply(kept.size()));
    Loc exit = Loc.of(world, new Vec3(end.x(), Math.floor(end.y() + 1.0E-6D), end.z()));
    return new Plan(kept, dir, exit, width, kept.get(0).get(0).type());
  }

  private static long key(int x, int y, int z) {
    return ((long) x & 0x3FFFFFFL) << 38 | ((long) z & 0x3FFFFFFL) << 12 | ((long) y & 0xFFFL);
  }

  private record Plan(List<List<BlockRef>> columns, Vec3 dir, Loc exit, int width, Id face) {
  }

  private static final class Drive {
    private final Plan plan;
    private final int slot;
    private final int level;
    private final Vec3 origin;
    private final Set<UUID> struck = new HashSet<>();
    private int tick;
    private int broken;
    private TaskHandle task;

    private Drive(Plan plan, int slot, int level, Vec3 origin) {
      this.plan = plan;
      this.slot = slot;
      this.level = level;
      this.origin = origin;
    }

    private void stop() {
      TaskHandle running = task;
      if (running != null) {
        running.cancel();
      }
    }
  }

  @ConfigDescription("Sneak with the shield raised, facing soft ground, and swap hands to ram a tunnel through it with your shovel.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the ram drives forward at levels 1, 2 and 3.", impact = "Higher values tunnel farther; the cap is 8.")
    int[] distanceByLevel = {4, 6, 8};
    @ConfigDoc(value = "Width of the tunnel at levels 1, 2 and 3, in blocks.", impact = "Higher values cut a wider tunnel and use more shovel durability.")
    int[] widthByLevel = {1, 1, 2};
    @ConfigDoc(value = "Height of the tunnel, in blocks.", impact = "Higher values cut a taller tunnel.")
    int height = 2;
    @ConfigDoc(value = "Damage to each creature in the line at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] damageByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the face cracks before the ram starts.", impact = "Higher values give targets more warning.")
    int windupTicks = 4;
    @ConfigDoc(value = "Ticks the ram takes to drive its full length.", impact = "Lower values ram faster.")
    int driveTicks = 12;
    @ConfigDoc(value = "Columns the ram breaks ahead of where it has reached.", impact = "Higher values clear the way earlier.")
    int breakLead = 1;
    @ConfigDoc(value = "Longest stretch of open air the ram crosses, in blocks.", impact = "Higher values tunnel across wider gaps.")
    int maxAirGap = 2;
    @ConfigDoc(value = "Most blocks one ram breaks.", impact = "Lower values bound the work and the shovel wear of a single drive.")
    int maxBlocks = 32;
    @ConfigDoc(value = "Half width of the box swept for creatures along the line, in blocks.", impact = "Higher values strike creatures farther to the side.")
    double sweepHalfWidth = 0.9D;
    @ConfigDoc(value = "Height of the box swept for creatures, in blocks.", impact = "Higher values strike taller creatures higher up.")
    double sweepHeight = 2D;
    @ConfigDoc(value = "Blocks around the exit where creatures are also struck.", impact = "Higher values catch creatures waiting at the far side.")
    double exitRadius = 1D;
    @ConfigDoc(value = "Blocks a struck creature is knocked aside.", impact = "Higher values knock creatures farther.")
    double knockbackBlocks = 3D;
    @ConfigDoc(value = "Shove speed per block of knockback.", impact = "Higher values shove harder.")
    double knockSpeedPerBlock = 0.3D;
    @ConfigDoc(value = "Upward push of the knockback.", impact = "Higher values tip creatures off their feet.")
    double knockLift = 0.2D;
    @ConfigDoc(value = "Ticks of Slowness on a struck creature; players are only pushed.", impact = "Higher values hold creatures back longer.")
    int slowTicks = 40;
    @ConfigDoc(value = "Slowness amplifier on a struck creature; 1 is Slowness II.", impact = "Higher values slow creatures more.")
    int slowAmplifier = 1;
    @ConfigDoc(value = "Most creatures one ram strikes.", impact = "Lower values cap work in large crowds.")
    int maxTargets = 16;
    @ConfigDoc(value = "Soft blocks the ram breaks; stone, sand and gravel are never on this list.", impact = "Add soft blocks the ram may tunnel through.")
    List<String> softBlocks = new ArrayList<>(List.of("minecraft:dirt", "minecraft:grass_block", "minecraft:podzol",
        "minecraft:mycelium", "minecraft:coarse_dirt", "minecraft:rooted_dirt", "minecraft:clay", "minecraft:mud",
        "minecraft:moss_block", "minecraft:soul_soil", "minecraft:snow_block"));
    @ConfigDoc(value = "Blocks that fall when what holds them is broken, besides any concrete powder; the ram stops before a column under one.", impact = "Add blocks that must never be left to collapse onto the tunnel.")
    List<String> fallingBlocks = new ArrayList<>(List.of("minecraft:sand", "minecraft:red_sand", "minecraft:gravel",
        "minecraft:anvil", "minecraft:chipped_anvil", "minecraft:damaged_anvil", "minecraft:pointed_dripstone"));
    @ConfigDoc(value = "Blocks the ram stops before besides fluids.", impact = "Add blocks the ram should never run into.")
    List<String> stopBlocks = new ArrayList<>(List.of("minecraft:fire", "minecraft:soul_fire", "minecraft:powder_snow",
        "minecraft:cactus", "minecraft:magma_block", "minecraft:sweet_berry_bush"));

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
