package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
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
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/** Seaborne leading Kinetics, third ability: a thrown trident hit throws the mobs around its target back in a Windburst. */
public final class GustTrident extends PairAbility<GustTrident.Config> {
  private static final Set<Id> WATERY = Set.of(Id.minecraft("water"), Id.minecraft("bubble_column"), Id.minecraft("kelp"),
      Id.minecraft("kelp_plant"), Id.minecraft("seagrass"), Id.minecraft("tall_seagrass"));
  private static final Id PHANTOM_FLAP = Id.minecraft("entity.phantom.flap");

  public GustTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, byLevel(getConfig().mobsByLevel, level), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    Vec3 center = target.location().position();
    int pushed = 0;
    for (LivingRef mob : SeaborneKit.around(player, target.location(), byLevel(getConfig().radiusByLevel, level))) {
      if (pushed >= byLevel(getConfig().mobsByLevel, level)) {
        break;
      }
      if (mob.uuid().equals(target.uuid()) || mob instanceof PlayerRef || !canDamageTarget(player, mob)) {
        continue;
      }
      Vec3 away = mob.location().position().subtract(center).withY(0D);
      Vec3 push = (away.lengthSquared() < 1.0E-4D ? new Vec3(1D, 0D, 0D) : away.normalize())
          .multiply(getConfig().strength).withY(getConfig().lift);
      AdaptApi.scheduler().runEntity(mob, () -> mob.setVelocity(push));
      pushed++;
    }
    if (pushed == 0) {
      return Outcome.MISSED;
    }
    double radius = byLevel(getConfig().radiusByLevel, level);
    boolean grounded = target.isOnGround();
    FxArgs.Builder args = FxArgs.builder().number("radius", radius).flag("grounded", grounded);
    if (!grounded) {
      args.number("plane", plane(target));
    }
    AtomicBoolean wave = new AtomicBoolean();
    Fx.cue(this, target, new FxCue(SeaborneDeclarations.Cues.GUST_TRIDENT, args.build()), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fallback) -> {
          if (wave.compareAndSet(false, true)) {
            Looks.waveRig(this, target.location(), 0.4D, radius, 10, new Rgb(230, 240, 245), FxKind.AESTHETIC, player);
          }
          fallback.particle(Particles.GUST, 2, 0D, 0.5D, 0D, 0.3D, 0D)
              .sound(PHANTOM_FLAP, 0.8F, 0.8F);
        });
    return Outcome.INSTANT;
  }

  /**
   * The height Gust Trident's ring lies at for a target off the ground: the water surface when it swims just under it,
   * else its body centre.
   */
  static double plane(LivingRef target) {
    Loc feet = target.location();
    double centre = feet.y() + target.height() * 0.5D;
    if (!target.isInWater()) {
      return centre;
    }
    BlockRef block = feet.world().blockAt(feet.blockPos());
    while (block.y() <= centre + 1D && WATERY.contains(block.type())) {
      block = block.relative(BlockFace.UP);
    }
    return block.y() <= centre + 1D ? block.y() : centre;
  }

  @ConfigDescription("A thrown trident hit pushes the mobs around its target away in a small Windburst.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Push radius around the target in blocks at levels 1, 2 and 3.", impact = "Higher values push mobs from farther away.")
    double[] radiusByLevel = {3D, 5D, 6D};
    @ConfigDoc(value = "Most mobs pushed at levels 1, 2 and 3.", impact = "Higher values clear more of a crowd.")
    int[] mobsByLevel = {4, 6, 8};
    @ConfigDoc(value = "Sideways push strength in blocks per tick.", impact = "Higher values throw mobs farther.")
    double strength = 1.2D;
    @ConfigDoc(value = "Upward push in blocks per tick.", impact = "Higher values lift pushed mobs higher.")
    double lift = 0.4D;
  }
}
