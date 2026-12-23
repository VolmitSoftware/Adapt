package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.upgraded.LivingWall;
import art.arcane.adapt.content.fx.ElementLooks;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ExplosionPrimeEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Nether leading Blocking, second ability: a planted Living Wall glows hot. Hostile mobs pressing it are seared each
 * second, ghast fireballs, blaze shots and wither skulls that hit its glass die there with no blast, and each one caught
 * adds to a burst of fire released once when the owner picks the wall back up.
 */
public final class MoltenWall extends PairAbility<MoltenWall.Config> {
  private static final Set<Id> CAUGHT = Set.of(Id.minecraft("fireball"), Id.minecraft("small_fireball"),
      Id.minecraft("wither_skull"));
  private static final DataKey<Byte> SNUFFED = DataKey.adapt("molten-wall-snuffed", DataCodecs.BYTE);

  private final Map<UUID, Wall> walls = playerState();
  private final Subscription listener;

  public MoltenWall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("orange_stained_glass"));
    requires(LivingWall.ID);
    listener = LivingWall.onWall(new LivingWall.WallListener() {
      @Override
      public void planted(PlayerRef owner, List<BlockRef> glass) {
        plant(owner, glass);
      }

      @Override
      public void lifted(PlayerRef owner, boolean pickedUp) {
        lift(owner, pickedUp);
      }
    });
  }

  @Override
  public void unregister() {
    listener.cancel();
    walls.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 0), 1);
    statLore(v, "+" + Format.f(getConfig().burstPerShot, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().burstCapByLevel, level), 0), 3);
    statLore(v, Format.f(getConfig().burstRadius, 0), 4);
  }

  private void plant(PlayerRef owner, List<BlockRef> glass) {
    int level = getActiveLevel(owner);
    if (level <= 0 || glass.isEmpty()) {
      walls.remove(owner.uuid());
      return;
    }
    Wall wall = new Wall(owner, List.copyOf(glass), level);
    walls.put(owner.uuid(), wall);
    AdaptApi.scheduler().runAt(wall.center, () -> pulse(wall), 1L);
  }

  /** Once a second while the wall stands: sear the hostile mobs against it and keep its glow up. */
  private void pulse(Wall wall) {
    if (walls.get(wall.owner.uuid()) != wall || !wall.owner.isOnline()) {
      return;
    }
    double dps = byLevel(getConfig().searDpsByLevel, wall.level);
    int seared = 0;
    for (LivingRef mob : pressing(wall)) {
      if (NetherBurn.sear(this, mob, dps, getConfig().searRefreshTicks, wall.owner)) {
        seared++;
      }
    }
    int pressed = seared;
    cue(wall.center, new FxCue(NetherDeclarations.Cues.MOLTEN_WALL, FxArgs.builder()
            .vector("along", wall.along)
            .number("width", wall.width)
            .integer("pressed", pressed)
            .build()), FxPriority.TRAIL, FxKind.AESTHETIC, wall.owner, (FxEmitter fallback) -> {
          for (BlockRef block : wall.glass) {
            if (block.y() == wall.baseY) {
              Loc base = block.center();
              fallback.particle(Particles.FLAME, 1, base.x() - wall.center.x(), base.y() - 0.45D - wall.center.y(),
                  base.z() - wall.center.z(), 0.3D, 0.01D);
            }
          }
          fallback.particle(Particles.SMALL_FLAME, 2 + pressed, 0D, 0.6D, 0D, wall.width * 0.4D, 0.01D);
        });
    AdaptApi.scheduler().runAt(wall.center, () -> pulse(wall), getConfig().pulseTicks);
  }

  /** The hostile mobs within reach of any glass block of the wall; never a player, a pet or an ally. */
  private List<LivingRef> pressing(Wall wall) {
    double reach = getConfig().contactReach;
    double half = wall.width * 0.5D + reach + 0.5D;
    return wall.center.world().entitiesIn(Box.around(wall.center.position(), half, wall.height + reach, half),
            (EntityRef candidate) -> candidate instanceof LivingRef living && !(candidate instanceof PlayerRef)
                && !candidate.isDead() && candidate.isValid() && hostile(living) && touches(wall, living, reach)
                && !isProtectedFriendly(wall.owner, living) && TargetRules.harmable(this, wall.owner, living))
        .stream().map((EntityRef entity) -> (LivingRef) entity).limit(getConfig().maxSeared).toList();
  }

  private static boolean hostile(LivingRef living) {
    return (living.has(EntityTrait.ENEMY) || living.has(EntityTrait.MONSTER)) && living.tameOwner() == null;
  }

  private static boolean touches(Wall wall, LivingRef living, double reach) {
    Vec3 at = living.location().position();
    for (BlockRef block : wall.glass) {
      Loc c = block.center();
      if (Math.abs(at.x() - c.x()) <= 0.5D + reach && Math.abs(at.z() - c.z()) <= 0.5D + reach
          && at.y() <= c.y() + 0.5D && at.y() + living.height() >= c.y() - 0.5D) {
        return true;
      }
    }
    return false;
  }

  /** A fireball, blaze shot or wither skull striking the wall's glass is put out there and feeds the burst. */
  @Handle(priority = EventPriority.HIGH)
  public void on(ProjectileHitEvent e) {
    ProjectileRef shot = e.projectile();
    BlockRef block = e.hitBlock();
    if (block == null || !CAUGHT.contains(shot.type())) {
      return;
    }
    Wall wall = wallOf(block);
    if (wall == null || (shot.shooter() instanceof PlayerRef shooter && shooter.uuid().equals(wall.owner.uuid()))) {
      return;
    }
    e.setCancelled(true);
    shot.data().set(SNUFFED, (byte) 1);
    Loc at = shot.location();
    shot.remove();
    wall.caught++;
    double burst = burst(wall.caught, wall.level);
    cue(at, new FxCue(NetherDeclarations.Cues.MOLTEN_WALL, FxArgs.builder()
            .flag("fizzle", true)
            .number("burst", burst / byLevel(getConfig().burstCapByLevel, wall.level))
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, wall.owner, (FxEmitter fallback) -> fallback
        .burst(Particles.LARGE_SMOKE, 6, 0.3D)
        .burst(Particles.FLAME, 4, 0.25D)
        .sound(Sounds.BLOCK_FIRE_EXTINGUISH, 0.8F, 1.0F));
  }

  /** The game still sets off a fireball or wither skull whose hit on a block was cancelled. */
  @Handle(priority = EventPriority.LOW)
  public void on(ExplosionPrimeEvent e) {
    if (e.entity() instanceof ProjectileRef shot && shot.data().has(SNUFFED)) {
      e.setCancelled(true);
    }
  }

  private @Nullable Wall wallOf(BlockRef block) {
    for (Wall wall : walls.values()) {
      if (wall.contains(block)) {
        return wall;
      }
    }
    return null;
  }

  /** The burst {@code caught} shots build at {@code level}: a fixed amount each, up to the level's cap. */
  double burst(int caught, int level) {
    return Math.min(byLevel(getConfig().burstCapByLevel, level), caught * getConfig().burstPerShot);
  }

  private void lift(PlayerRef owner, boolean pickedUp) {
    Wall wall = walls.remove(owner.uuid());
    if (wall == null || !pickedUp || wall.caught <= 0 || getActiveLevel(owner) <= 0) {
      return;
    }
    fire(owner, null, wall.center, false, wall);
  }

  @Override
  public Outcome run(BlockUse use) {
    Wall wall = context(Wall.class);
    if (wall == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    double burst = burst(wall.caught, wall.level);
    double radius = getConfig().burstRadius;
    List<LivingRef> hit = NetherKit.blast(this, owner, wall.center, radius, burst, getConfig().edgeShare,
        getConfig().burstSearTicks, getConfig().burstKnockback, getConfig().playerShare,
        (LivingRef living) -> TargetRules.harmable(this, owner, living));
    Loc at = wall.center;
    cue(at, new FxCue(NetherDeclarations.Cues.MOLTEN_WALL, FxArgs.builder()
            .flag("burst", true)
            .number("radius", radius)
            .number("width", wall.width)
            .vector("along", wall.along)
            .integer("hits", hit.size())
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> {
          fallback.ring(Particles.FLAME, radius, Math.max(12, (int) Math.round(radius * 6D)), 0.1D)
              .burst(Particles.LAVA, 6, 0.5D)
              .burst(Particles.SMOKE, 8, 0.8D)
              .chord(Sounds.ITEM_FIRECHARGE_USE, 0.9F, 0.8F, Sounds.ENTITY_BLAZE_SHOOT, 0.5F, 0.7F);
          ElementLooks.flamesRig(this, at, radius * 0.6D, 1.2D, false, 14, FxKind.AESTHETIC, owner);
        });
    return Outcome.QUIET;
  }

  /** One planted wall: its glass, the level it was planted at and the shots it has caught. */
  private static final class Wall {
    final PlayerRef owner;
    final List<BlockRef> glass;
    final int level;
    final Loc center;
    final Vec3 along;
    final double width;
    final double height;
    final int baseY;
    int caught;

    Wall(PlayerRef owner, List<BlockRef> glass, int level) {
      this.owner = owner;
      this.glass = glass;
      this.level = level;
      double x = 0D;
      double z = 0D;
      int minX = Integer.MAX_VALUE;
      int maxX = Integer.MIN_VALUE;
      int minY = Integer.MAX_VALUE;
      int maxY = Integer.MIN_VALUE;
      int minZ = Integer.MAX_VALUE;
      int maxZ = Integer.MIN_VALUE;
      for (BlockRef block : glass) {
        x += block.x() + 0.5D;
        z += block.z() + 0.5D;
        minX = Math.min(minX, block.x());
        maxX = Math.max(maxX, block.x());
        minY = Math.min(minY, block.y());
        maxY = Math.max(maxY, block.y());
        minZ = Math.min(minZ, block.z());
        maxZ = Math.max(maxZ, block.z());
      }
      baseY = minY;
      center = new Loc(glass.get(0).world(), x / glass.size(), minY, z / glass.size());
      along = (maxX - minX) >= (maxZ - minZ) ? new Vec3(1D, 0D, 0D) : new Vec3(0D, 0D, 1D);
      width = Math.max(maxX - minX, maxZ - minZ) + 1D;
      height = maxY - minY + 1D;
    }

    boolean contains(BlockRef block) {
      for (BlockRef cell : glass) {
        if (cell.x() == block.x() && cell.y() == block.y() && cell.z() == block.z()
            && cell.world().equals(block.world())) {
          return true;
        }
      }
      return false;
    }
  }

  @ConfigDescription("A planted Living Wall glows hot: it sears mobs pressing it, puts out fireballs and bursts when picked up.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sear damage per second on hostile mobs against the wall, at levels 1, 2 and 3.", impact = "Higher values burn crowds at the wall faster.")
    double[] searDpsByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "How long each pulse's sear lasts, in ticks; it is refreshed while the mob stays at the wall.", impact = "Higher values keep mobs burning after they leave the wall.")
    int searRefreshTicks = 30;
    @ConfigDoc(value = "Ticks between the wall's sear pulses.", impact = "Lower values check for mobs more often and cost more server time.")
    long pulseTicks = 20L;
    @ConfigDoc(value = "How far from the glass a mob still counts as pressing the wall, in blocks.", impact = "Higher values sear mobs standing further off.")
    double contactReach = 0.8D;
    @ConfigDoc(value = "Most mobs one pulse sears.", impact = "Higher values burn bigger crowds and cost more server time.")
    int maxSeared = 12;
    @ConfigDoc(value = "Burst damage each caught fireball, blaze shot or wither skull adds.", impact = "Higher values make each catch count for more.")
    double burstPerShot = 2D;
    @ConfigDoc(value = "Most burst damage at levels 1, 2 and 3.", impact = "Higher values reward catching many shots.")
    double[] burstCapByLevel = {10D, 15D, 20D};
    @ConfigDoc(value = "Burst radius around the wall's middle, in blocks.", impact = "Higher values reach more of the crowd.")
    double burstRadius = 4D;
    @ConfigDoc(value = "Share of the burst damage left at the edge of its radius.", impact = "Higher values hurt the edge of the crowd more.")
    double edgeShare = 0.5D;
    @ConfigDoc(value = "How long the burst sears what it hits, in ticks.", impact = "Higher values burn longer.")
    int burstSearTicks = 60;
    @ConfigDoc(value = "Push the burst gives each creature away from the wall.", impact = "Higher values throw creatures further.")
    double burstKnockback = 0.8D;
    @ConfigDoc(value = "Share of the burst damage a player takes; players are never seared by the wall.", impact = "Higher values make the burst stronger in PvP.")
    double playerShare = 0.5D;
  }
}
