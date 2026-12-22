package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.architect.ArchitectBrickbat;
import art.arcane.adapt.content.adaptation.crafting.HeldItems;
import art.arcane.adapt.content.adaptation.sword.SwordsCrimsonCyclone;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.BlockDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerDeathEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Architect, first ability: a crimson slash flings the building blocks you carry into a ring that
 * orbits you, battering creatures that come close and stopping incoming arrows, then returns them to your pack.
 */
public final class Orrery extends PairAbility<Orrery.Config> {
  private static final double TURN = Math.PI * 2D;
  private static final Set<Id> CAUGHT = Set.of(Id.minecraft("arrow"), Id.minecraft("spectral_arrow"),
      Id.minecraft("trident"), Id.minecraft("small_fireball"));
  private static final Id SMALL_FIREBALL = Id.minecraft("small_fireball");
  private static final Vec3 PIVOT = new Vec3(0.5D, 0.5D, 0.5D);
  private static final int RETURN_TICKS = 4;

  private final Map<UUID, Ring> rings = new ConcurrentHashMap<>();
  private final List<Subscription> releases;

  public Orrery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone"));
    releases = List.of(
        TempestFlow.onSlash((PlayerRef player, double damage, Vec3 facing, List<LivingRef> hit, boolean full) -> released(player)),
        SwordsCrimsonCyclone.onRelease((PlayerRef player, Double radius) -> released(player)));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().blocksByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50D, 0), 2);
    statLore(v, "+" + Format.f(byLevel(getConfig().bonusDamageByLevel, level), 0), 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    for (Subscription release : releases) {
      release.cancel();
    }
    for (Ring ring : List.copyOf(rings.values())) {
      stop(ring, true);
    }
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Ring ring = rings.get(e.player().uuid());
    if (ring != null) {
      stop(ring, true);
    }
  }

  /** Held Items drops the held blocks at LOWEST; the ring only has to vanish. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerDeathEvent e) {
    Ring ring = rings.get(e.player().uuid());
    if (ring != null) {
      stop(ring, false);
    }
  }

  private void released(PlayerRef player) {
    if (getActiveLevel(player) > 0 && !rings.containsKey(player.uuid())
        && carried(player) >= getConfig().minBlocks) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    if (rings.containsKey(player.uuid())) {
      return Outcome.MISSED;
    }
    HeldItems.Escrow escrow = HeldItems.take(player, wanted(player, byLevel(getConfig().blocksByLevel, level)), getId());
    List<Id> stones = new ArrayList<>();
    for (ItemRef held : escrow.items()) {
      for (int i = 0; i < held.amount(); i++) {
        stones.add(held.type());
      }
    }
    if (stones.size() < getConfig().minBlocks) {
      escrow.giveBack();
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().durationTicksByLevel, level);
    Ring ring = new Ring(player, level, escrow, List.copyOf(stones), ticks);
    rings.put(player.uuid(), ring);
    ring.rig = DisplayRig.open(this, player.location(), getConfig().viewReach, ticks + RETURN_TICKS + 2,
        FxKind.FUNCTIONAL, player, (PlayerRef viewer) -> true);
    if (ring.rig != null) {
      Vec3 scale = new Vec3(getConfig().stoneScale, getConfig().stoneScale, getConfig().stoneScale);
      for (int i = 0; i < stones.size(); i++) {
        ring.parts.add(ring.rig.block(stones.get(i), DisplayRig.pinned(ring.offset(i, 0), Quat.IDENTITY, scale, PIVOT), null));
      }
      ring.rig.reveal();
    }
    ring.task = AdaptApi.scheduler().repeatEntity(player, () -> tick(ring), 1L, 1L, () -> stop(ring, true));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    cue(player.location().add(0D, getConfig().chestHeight, 0D), phaseCue(0, stones.get(0)), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(stones.get(0))), 8, 0D, 0D, 0D, getConfig().radius * 0.5D, 0D)
            .sound(Sounds.BLOCK_STONE_PLACE, 0.8F, 0.8F));
    SwordsPack.card(this, player.location().add(0D, getConfig().chestHeight, 0D), player, PackLook.BLUEPRINT_RING,
        SkillMaterial.ARCHITECT_CHALK, getConfig().radius * 2D, 10);
    return Outcome.QUIET;
  }

  private void tick(Ring ring) {
    PlayerRef player = ring.player;
    if (!player.isOnline() || player.isDead()) {
      stop(ring, true);
      return;
    }
    int age = ++ring.age;
    if (age > ring.ticks) {
      finish(ring);
      return;
    }
    Vec3 center = player.location().position().add(0D, getConfig().chestHeight, 0D);
    pose(ring, center);
    if (ring.rig != null && age % getConfig().revealEveryTicks == 0) {
      ring.rig.reveal();
    }
    strike(ring, center, ring.angle(age - 1), ring.angle(age));
    catchShots(ring, center);
  }

  private void pose(Ring ring, Vec3 center) {
    if (ring.rig == null) {
      if (ring.age % getConfig().particleEveryTicks == 0) {
        Vec3 feet = center.add(0D, -getConfig().chestHeight, 0D);
        for (int i = 0; i < ring.stones.size(); i++) {
          Vec3 at = feet.add(ring.offset(i, ring.age));
          fx(new Loc(ring.player.world(), at.x(), at.y(), at.z(), 0F, 0F), FxPriority.COMBAT, FxKind.FUNCTIONAL, ring.player)
              .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(ring.stones.get(i))), 2, 0D, 0D, 0D, 0.1D, 0D);
        }
      }
      return;
    }
    if (AdaptApi.scheduler().isRegionized() && !AdaptApi.scheduler().owns(ring.rig.anchor())) {
      return;
    }
    Vec3 shift = center.subtract(ring.rig.anchor().position()).add(0D, -getConfig().chestHeight, 0D);
    Vec3 scale = new Vec3(getConfig().stoneScale, getConfig().stoneScale, getConfig().stoneScale);
    for (int i = 0; i < ring.parts.size(); i++) {
      BlockDisplayRef part = ring.parts.get(i);
      if (part != null) {
        ring.rig.pose(part, DisplayRig.pinned(ring.offset(i, ring.age).add(shift), Quat.IDENTITY, scale, PIVOT), 1);
      }
    }
  }

  private void strike(Ring ring, Vec3 center, double from, double to) {
    PlayerRef player = ring.player;
    double radius = getConfig().radius;
    double half = getConfig().stoneScale * 0.5D;
    double box = radius + half + 1D;
    int seen = 0;
    for (EntityRef entity : player.world().nearbyEntities(center, box, half + 2D, box)) {
      if (seen >= getConfig().maxTargets) {
        break;
      }
      if (!(entity instanceof LivingRef living) || living.uuid().equals(player.uuid()) || living.isDead()
          || (!(living instanceof PlayerRef) && !living.has(EntityTrait.ENEMY))) {
        continue;
      }
      seen++;
      Integer last = ring.struck.get(living.uuid());
      Vec3 at = living.location().position();
      if ((last != null && ring.age - last < getConfig().perTargetTicks) || at.y() > center.y() + half
          || at.y() + living.height() < center.y() - half) {
        continue;
      }
      double dx = at.x() - center.x();
      double dz = at.z() - center.z();
      double distance = Math.sqrt((dx * dx) + (dz * dz));
      double reach = half + (living.width() * 0.5D);
      if (Math.abs(distance - radius) > reach) {
        continue;
      }
      int stone = sweptStone(from, to, Math.atan2(dz, dx), reach / radius, ring.stones.size());
      if (stone >= 0 && TargetRules.harmable(this, player, living)) {
        ring.struck.put(living.uuid(), ring.age);
        hit(ring, living, ring.stones.get(stone), distance > 1.0E-6D ? new Vec3(dx / distance, 0D, dz / distance) : Vec3.ZERO);
      }
    }
  }

  private void hit(Ring ring, LivingRef target, Id block, Vec3 outward) {
    PlayerRef player = ring.player;
    double share = target instanceof PlayerRef ? getConfig().playerShare : 1D;
    double damage = (heftDamage(block) + byLevel(getConfig().bonusDamageByLevel, ring.level)) * share;
    AdaptApi.scheduler().runEntity(target, () -> AbilityDamage.deal(target, damage, player));
    if (!TargetRules.isBoss(target)) {
      Vec3 push = outward.multiply(getConfig().knockbackSpeed * share);
      target.setVelocity(target.velocity().add(new Vec3(push.x(), getConfig().knockbackLift * share, push.z())));
    }
    Loc contact = target.location().add(0D, target.height() * 0.5D, 0D);
    cue(contact, phaseCue(1, block), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(block)), 8, 0D, 0D, 0D, 0.25D, 0D)
        .sound(Sounds.BLOCK_STONE_HIT, 0.9F, 0.9F));
  }

  private void catchShots(Ring ring, Vec3 center) {
    PlayerRef player = ring.player;
    double radius = getConfig().radius;
    double half = getConfig().stoneScale * 0.5D;
    double box = radius + getConfig().shotLookahead;
    for (EntityRef entity : player.world().nearbyEntities(center, box, half + 2D, box)) {
      if (!(entity instanceof ProjectileRef shot) || !caught(shot) || shot.isInBlock()
          || ring.caught.contains(shot.uuid()) || player.uuid().equals(shot.shooterId())) {
        continue;
      }
      Vec3 at = shot.location().position();
      if (Math.abs(at.y() - center.y()) > half + getConfig().shotBandPad
          || !crosses(at.subtract(center), shot.velocity(), radius + half)) {
        continue;
      }
      ring.caught.add(shot.uuid());
      if (SMALL_FIREBALL.equals(shot.type())) {
        shot.remove();
      } else {
        shot.setVelocity(new Vec3(0D, -getConfig().dropSpeed, 0D));
      }
      cue(shot.location(), phaseCue(2, ring.stones.get(0)), FxPriority.COMBAT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.CRIT, 4, 0D, 0D, 0D, 0.1D, 0.05D).sound(Sounds.ENTITY_ARROW_HIT, 0.8F, 1.1F));
    }
  }

  private void finish(Ring ring) {
    int crumble = (int) Math.floor(ring.stones.size() * getConfig().crumbleShare);
    for (int i = 0; i < crumble; i++) {
      ring.escrow.crumble(AdaptApi.platform().host().items().create(ring.stones.get(i), 1), 1);
    }
    PlayerRef player = ring.player;
    if (ring.rig != null) {
      Vec3 chest = player.location().position().subtract(ring.rig.anchor().position()).add(0D, getConfig().chestHeight, 0D);
      Vec3 small = new Vec3(0.2D, 0.2D, 0.2D);
      for (BlockDisplayRef part : ring.parts) {
        if (part != null) {
          ring.rig.pose(part, DisplayRig.pinned(chest, Quat.IDENTITY, small, PIVOT), RETURN_TICKS);
        }
      }
      DisplayRig rig = ring.rig;
      rig.later(RETURN_TICKS, rig::close);
      ring.rig = null;
    }
    cue(player.location().add(0D, getConfig().chestHeight, 0D), phaseCue(3, ring.stones.get(0)), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(Sounds.ENTITY_ITEM_PICKUP, 0.7F, 0.9F));
    stop(ring, true);
  }

  private void stop(Ring ring, boolean giveBack) {
    if (!rings.remove(ring.player.uuid(), ring)) {
      return;
    }
    if (ring.task != null) {
      ring.task.cancel();
    }
    if (ring.rig != null) {
      ring.rig.close();
    }
    if (giveBack) {
      ring.escrow.giveBack();
    }
  }

  private FxCue phaseCue(int phase, Id block) {
    return new FxCue(SwordsDeclarations.CUE_ORRERY, FxArgs.builder().integer("phase", phase).id("block", block)
        .number("radius", getConfig().radius).build());
  }

  /** Brickbat's damage for a thrown block of {@code type} at the top level, kept within its bounds. */
  double heftDamage(Id type) {
    return Math.max(getConfig().heftDamageMin, Math.min(getConfig().heftDamageMax,
        ArchitectBrickbat.heft(type) * getConfig().heftDamagePerPoint));
  }

  /**
   * The stone of {@code count} whose sweep from {@code from} to {@code to} (ring turn angles in radians) passed
   * {@code angle} within {@code tolerance}, or -1.
   */
  static int sweptStone(double from, double to, double angle, double tolerance, int count) {
    double arc = to - from;
    for (int i = 0; i < count; i++) {
      double start = from + (TURN * i / count);
      double delta = ((angle - start) % TURN + TURN) % TURN;
      if (delta <= arc + tolerance || delta >= TURN - tolerance) {
        return i;
      }
    }
    return -1;
  }

  /** Whether a shot at {@code offset} from the ring's centre moving {@code velocity} comes in across {@code radius}. */
  static boolean crosses(Vec3 offset, Vec3 velocity, double radius) {
    double x = offset.x();
    double z = offset.z();
    if ((x * x) + (z * z) <= radius * radius) {
      return false;
    }
    double vx = velocity.x();
    double vz = velocity.z();
    double speed = (vx * vx) + (vz * vz);
    double along = speed < 1.0E-9D ? 0D : Math.max(0D, Math.min(1D, -((x * vx) + (z * vz)) / speed));
    double nx = x + (vx * along);
    double nz = z + (vz * along);
    return (nx * nx) + (nz * nz) <= radius * radius;
  }

  private static boolean caught(ProjectileRef shot) {
    return shot.has(EntityTrait.ARROW) || CAUGHT.contains(shot.type());
  }

  private static boolean spendable(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && ArchitectBrickbat.throwable(item);
  }

  /** Plain building blocks in the player's pack, armor and off hand aside. */
  private static int carried(PlayerRef player) {
    int count = 0;
    for (ItemRef item : player.inventory().contents()) {
      if (spendable(item)) {
        count += item.amount();
      }
    }
    if (spendable(player.inventory().offHand())) {
      count -= player.inventory().offHand().amount();
    }
    return count;
  }

  private static List<ItemRef> wanted(PlayerRef player, int count) {
    List<ItemRef> wanted = new ArrayList<>();
    int left = count;
    for (ItemRef item : player.inventory().contents()) {
      if (left <= 0) {
        break;
      }
      if (spendable(item)) {
        int take = Math.min(left, item.amount());
        wanted.add(item.copyWithAmount(take));
        left -= take;
      }
    }
    return wanted;
  }

  /** One live ring: its blocks, held out of the inventory, and their display parts. */
  private final class Ring {
    final PlayerRef player;
    final int level;
    final HeldItems.Escrow escrow;
    final List<Id> stones;
    final int ticks;
    final List<BlockDisplayRef> parts = new ArrayList<>();
    final Map<UUID, Integer> struck = new ConcurrentHashMap<>();
    final Set<UUID> caught = ConcurrentHashMap.newKeySet();
    volatile @Nullable DisplayRig rig;
    volatile @Nullable TaskHandle task;
    int age;

    Ring(PlayerRef player, int level, HeldItems.Escrow escrow, List<Id> stones, int ticks) {
      this.player = player;
      this.level = level;
      this.escrow = escrow;
      this.stones = stones;
      this.ticks = ticks;
    }

    double angle(int tick) {
      return TURN * tick / getConfig().ticksPerTurn;
    }

    /** Stone {@code index}'s offset from the feet at {@code tick}. */
    Vec3 offset(int index, int tick) {
      double angle = angle(tick) + (TURN * index / stones.size());
      double radius = getConfig().radius;
      return new Vec3(Math.cos(angle) * radius, getConfig().chestHeight, Math.sin(angle) * radius);
    }
  }

  @ConfigDescription("A crimson slash flings your carried building blocks into a ring that orbits you, hits creatures that come close and stops arrows.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Fewest plain building blocks you must carry for the ring to form.", impact = "Higher values ask for more stock before it works.")
    int minBlocks = 4;
    @ConfigDoc(value = "Blocks lifted into the ring at levels 1, 2 and 3.", impact = "Higher values guard more of the circle and hit more often.")
    int[] blocksByLevel = {4, 6, 8};
    @ConfigDoc(value = "Ticks the ring orbits at levels 1, 2 and 3.", impact = "Higher values keep the guard up longer.")
    int[] durationTicksByLevel = {100, 120, 160};
    @ConfigDoc(value = "Distance of the ring from you in blocks.", impact = "Higher values keep creatures farther off.")
    double radius = 2.5D;
    @ConfigDoc(value = "Height of the ring above your feet in blocks.", impact = "Higher values lift the band above shorter creatures.")
    double chestHeight = 1.2D;
    @ConfigDoc(value = "Ticks for one full turn of the ring.", impact = "Lower values spin it faster and hit sooner.")
    int ticksPerTurn = 20;
    @ConfigDoc(value = "Size of each ring block, where 1 is a full block.", impact = "Higher values widen the band that hits and catches.")
    double stoneScale = 1D;
    @ConfigDoc(value = "Damage per point of the block's heft, Brickbat's top-level rate.", impact = "Higher values make heavy stone hit harder.")
    double heftDamagePerPoint = 1.5D;
    @ConfigDoc(value = "Least heft damage one ring block deals.", impact = "Higher values make soft blocks hit harder.")
    double heftDamageMin = 0.5D;
    @ConfigDoc(value = "Most heft damage one ring block deals.", impact = "Lower values cap obsidian sooner.")
    double heftDamageMax = 12D;
    @ConfigDoc(value = "Damage added to each ring hit at levels 1, 2 and 3.", impact = "Higher values make every hit hurt more.")
    double[] bonusDamageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of damage and knockback a player you may fight takes.", impact = "Higher values make the ring harsher in PvP.")
    double playerShare = 0.5D;
    @ConfigDoc(value = "Outward speed of the knockback, about one block.", impact = "Higher values throw creatures farther.")
    double knockbackSpeed = 0.4D;
    @ConfigDoc(value = "Upward speed added with the knockback.", impact = "Higher values lift creatures off their feet.")
    double knockbackLift = 0.1D;
    @ConfigDoc(value = "Ticks before the ring can hit the same creature again.", impact = "Lower values let it hit more often.")
    int perTargetTicks = 20;
    @ConfigDoc(value = "Most creatures checked against the ring each tick.", impact = "Higher values cost more in big crowds.")
    int maxTargets = 12;
    @ConfigDoc(value = "Blocks beyond the ring a shot is looked for each tick.", impact = "Higher values catch faster shots.")
    double shotLookahead = 4D;
    @ConfigDoc(value = "Blocks above and below the band a shot still counts as crossing it.", impact = "Higher values catch shots aimed a little high or low.")
    double shotBandPad = 0.25D;
    @ConfigDoc(value = "Downward speed of a stopped arrow or trident.", impact = "Higher values drop it faster.")
    double dropSpeed = 0.1D;
    @ConfigDoc(value = "Share of the ring's blocks that crumble when it ends, rounded down.", impact = "Higher values spend more stock per use.")
    double crumbleShare = 0.25D;
    @ConfigDoc(value = "Blocks from you other players see the ring.", impact = "Higher values show it from farther off.")
    double viewReach = 48D;
    @ConfigDoc(value = "Ticks between checks for players who came into view of the ring.", impact = "Lower values show it sooner to newcomers.")
    int revealEveryTicks = 10;
    @ConfigDoc(value = "Ticks between particle marks of each ring block where the server shows no display entities.", impact = "Lower values draw the ring more densely in particle mode.")
    int particleEveryTicks = 2;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 16_000L, 12_000L};
    }
  }
}
