package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.rift.RiftBlinkPath;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SafeTeleport;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.RayHit;
import art.arcane.adapt.platform.world.WorldRef;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/**
 * Swords leading Nether, third ability: a sprinting sword swing at the edge of open lava, or a Lunge Strike over it,
 * carries you across with a stride, and you touch down on the far bank.
 */
public final class LavaLunge extends PairAbility<LavaLunge.Config> {
  private static final Id LAVA = Id.minecraft("lava");
  private static final Id FIRE_RESISTANCE = Id.minecraft("fire_resistance");
  private static final Id SURFACE = Id.adapt("swords/lava_lunge");

  public LavaLunge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().lavaBlocksByLevel, level), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !SwordsKit.lunging(attacker)) {
      return;
    }
    Loc bank = farBank(attacker, byLevel(getConfig().lavaBlocksByLevel, getActiveLevel(attacker)));
    if (bank != null) {
      fire(attacker, combat.target(), bank, false);
    }
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if ((e.action() != InteractAction.LEFT_CLICK_AIR && e.action() != InteractAction.LEFT_CLICK_BLOCK)
        || e.hand() != Hand.MAIN_HAND) {
      return;
    }
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (level <= 0 || !SwordsKit.isSword(e.item()) || !SwordsKit.lunging(player) || !nearGround(player)) {
      return;
    }
    int most = byLevel(getConfig().lavaBlocksByLevel, level);
    if (creatureInSwing(player, most + 3)) {
      return;
    }
    Loc bank = farBank(player, most);
    if (bank != null) {
      fire(player, null, bank, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc bank = use.at();
    if (bank == null || !SafeTeleport.allowsFixed(this, use.player(), bank)
        || !RiftBlinkPath.isSafeDestination(bank, use.player().height())) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Loc launch = player.location();
    Vec3 gap = bank.position().subtract(player.location().position()).withY(0D);
    double distance = Math.sqrt(gap.lengthSquared());
    Vec3 stride = gap.normalize().multiply(Math.min(getConfig().maxStrideSpeed, distance * getConfig().strideSpeedPerBlock))
        .withY(getConfig().strideLift);
    player.addEffect(EffectInstance.of(FIRE_RESISTANCE, getConfig().fireResistanceTicks, 0).withParticles(false));
    long landingTicks = getConfig().landingTicksBase + Math.round(distance * getConfig().landingTicksPerBlock);
    if (SurfacePort.current().grant(player, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, 1.5D,
        (int) landingTicks + 10)).isPresent() && LungeHelpers.LUNGE_PUSH.push(player, stride)) {
      fx(player.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .chord(Sounds.BLOCK_LAVA_POP, 0.7F, 1.2F, Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.6F);
      return Outcome.INSTANT;
    }
    AdaptApi.scheduler().runEntity(player, () -> {
      if (player.isOnline() && player.location().sameWorld(launch)
          && player.location().distanceSquared(launch) <= 4D && SafeTeleport.ready(this, player, bank)) {
        player.setVelocity(stride);
      }
    }, 1L);
    AdaptApi.scheduler().runEntity(player, () -> touchDown(player, launch, bank), landingTicks);
    cue(player.location(), new FxCue(SwordsPairCues.LAVA_STRIDE, FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
        .burst(Particles.FLAME, 12, 0.4D)
        .chord(Sounds.BLOCK_LAVA_POP, 0.7F, 1.2F, Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.4F, 1.6F));
    return Outcome.INSTANT;
  }

  /** Sets a stride that fell short down on the bank, only along a clear path it has already covered half of. */
  private void touchDown(PlayerRef player, Loc launch, Loc bank) {
    if (!SafeTeleport.ready(this, player, bank) || !LungeHelpers.standable(bank)
        || !overLava(player.location())) {
      return;
    }
    Loc at = player.location();
    Vec3 span = bank.position().subtract(launch.position()).withY(0D);
    double length = Math.sqrt(span.lengthSquared());
    if (length < 1.0E-6D) {
      return;
    }
    Vec3 direction = span.multiply(1D / length);
    double progress = at.position().subtract(launch.position()).withY(0D).dot(direction);
    Vec3 near = launch.position().add(direction.multiply(progress));
    if (progress < length * 0.5D || progress > length || Math.abs(at.y() - bank.y()) > 3D
        || at.position().subtract(near).withY(0D).lengthSquared() > 2.25D) {
      return;
    }
    for (double step = 0D; step < length - progress; step += 0.5D) {
      if (!clear(at.add(direction.multiply(step)))) {
        return;
      }
    }
    player.teleport(bank.withRotation(at.yaw(), at.pitch()), TeleportCause.PLUGIN);
  }

  /** Whether a living creature stands in the sword line within {@code range}; that swing belongs to it. */
  private static boolean creatureInSwing(PlayerRef player, double range) {
    Loc eye = player.eyeLocation();
    UUID self = player.uuid();
    RayHit hit = player.world().rayTraceEntityHit(eye.position(), eye.direction(), range, 0.3D,
        (EntityRef entity) -> entity instanceof LivingRef && !entity.uuid().equals(self)
            && !entity.has(EntityTrait.ARMOR_STAND));
    return hit != null && hit.entity() instanceof LivingRef;
  }

  /** Whether the player stands on the ground or within a block above it. */
  private static boolean nearGround(PlayerRef player) {
    Loc feet = player.location();
    return player.isOnGround() || feet.world().blockAt(feet.add(0D, -1D, 0D)).isSolid();
  }

  /**
   * The first spot past a strip of at most {@code most} lava blocks straight ahead where you can stand, or null. Every
   * column up to the bank must be open at the feet and head, so a wall over a moat ends the strip.
   */
  static @Nullable Loc farBank(PlayerRef player, int most) {
    Vec3 facing = LungeHelpers.facing(player);
    Loc feet = player.location();
    int lava = 0;
    for (int step = 1; step <= most + 3; step++) {
      Loc column = feet.add(facing.multiply(step));
      if (overLava(column)) {
        if (!clear(column)) {
          return null;
        }
        lava++;
        if (lava > most) {
          return null;
        }
        continue;
      }
      if (lava == 0) {
        if (step >= 2 || !clear(column)) {
          return null;
        }
        continue;
      }
      Loc spot = new Loc(column.world(), column.blockX() + 0.5D, column.blockY(), column.blockZ() + 0.5D);
      if (LungeHelpers.standable(spot)) {
        return spot;
      }
      if (LungeHelpers.standable(spot.add(0D, 1D, 0D))) {
        return spot.add(0D, 1D, 0D);
      }
      return null;
    }
    return null;
  }

  /** Whether a body passes through {@code column}: open feet (lava counts) and head. */
  private static boolean clear(Loc column) {
    WorldRef world = column.world();
    return world.blockAt(column).isPassable() && world.blockAt(column.add(0D, 1D, 0D)).isPassable();
  }

  private static boolean overLava(Loc at) {
    WorldRef world = at.world();
    return LAVA.equals(world.blockAt(at).type()) || LAVA.equals(world.blockAt(at.add(0D, -1D, 0D)).type());
  }

  @ConfigDescription("Swing a sword while sprinting toward open lava or use Lunge Strike to cross it. The stride checks the far bank and only corrects a short landing along the same path.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Widest strip of lava the lunge crosses at levels 1, 2 and 3, in blocks.", impact = "Higher values cross wider lava.")
    int[] lavaBlocksByLevel = {3, 4, 5};
    @ConfigDoc(value = "Forward speed per block of distance to the far bank.", impact = "Higher values throw you harder across.")
    double strideSpeedPerBlock = 0.22D;
    @ConfigDoc(value = "Most forward speed of the stride.", impact = "Higher values allow longer leaps.")
    double maxStrideSpeed = 1.6D;
    @ConfigDoc(value = "Upward speed of the stride.", impact = "Higher values arc the stride higher.")
    double strideLift = 0.42D;
    @ConfigDoc(value = "Fire Resistance given for the crossing, in ticks.", impact = "Higher values guard you longer against the lava.")
    int fireResistanceTicks = 60;
    @ConfigDoc(value = "Ticks before a short stride is set down on the far bank.", impact = "Higher values give the stride more time to land on its own.")
    long landingTicksBase = 10L;
    @ConfigDoc(value = "Ticks added per block of distance before the stride is set down.", impact = "Higher values give longer strides more time.")
    double landingTicksPerBlock = 2D;

    public Config() {
      cooldownMillisByLevel = new long[]{6500L, 4500L, 3000L};
    }
  }
}
