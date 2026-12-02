package art.arcane.adapt.content.mutation.pairs.pickaxe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.agility.AgilityWallJump;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityKernels;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.PickaxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;

/**
 * Pickaxes leading Agility, third ability: Ore Chisel's right click on an ore out of arm's reach pulls you up to it
 * and holds you against the face, as a Wall Jump latch would.
 */
public final class SeamLeap extends PairAbility<SeamLeap.Config> {
  private static final Id SLOW_FALLING = Id.minecraft("slow_falling");

  private Subscription key = Subscription.NONE;

  public SeamLeap(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("phantom_membrane"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().reachByLevel, level), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    key = BindingRoute.on(this, PickaxesDeclarations.Bindings.SEAM_LEAP, (PlayerRef player) -> pressed(player));
  }

  @Override
  public void unregister() {
    key.cancel();
    key = Subscription.NONE;
    super.unregister();
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (!BindingRoute.vanilla(e.player(), PickaxesDeclarations.Bindings.SEAM_LEAP) || (action != InteractAction.RIGHT_CLICK_AIR && action != InteractAction.RIGHT_CLICK_BLOCK)
        || (e.hand() != null && e.hand() != Hand.MAIN_HAND)) {
      return;
    }
    pressed(e.player());
  }

  private void pressed(PlayerRef player) {
    if (!player.isOnline() || getActiveLevel(player) <= 0 || !PickaxeSignals.chiselKey(player)
        || PickaxeSignals.active(AgilityWallJump.ID, player) == null) {
      return;
    }
    Loc eye = player.eyeLocation();
    BlockRef ore = player.world().rayTraceBlock(eye.position(), eye.direction(),
        byLevel(getConfig().reachByLevel, getActiveLevel(player)), false);
    if (ore == null || !ItemKinds.isOre(ore.state())
        || ore.center().distanceSquared(eye) <= getConfig().nearReach * getConfig().nearReach) {
      return;
    }
    fire(player, null, ore.center(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc ore = use.at();
    if (ore == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    Vec3 toward = ore.position().subtract(player.eyeLocation().position());
    double distance = toward.length();
    if (distance < 1.0E-3D) {
      return Outcome.MISSED;
    }
    double speed = Math.min(getConfig().maxSpeed, distance * getConfig().speedPerBlock);
    Vec3 pull = toward.normalize().multiply(speed).add(0D, getConfig().lift, 0D);
    if (MotionLedger.port().available() && MotionLedger.port().impulse(player, pull)) {
      player.setFallDistance(0F);
      Vec3 flat = toward.withY(0D);
      Vec3 normal = flat.lengthSquared() < 1.0E-6D ? new Vec3(0D, 0D, 1D) : flat.normalize().multiply(-1D);
      long travel = Math.max(2L, (long) Math.ceil(distance / Math.max(0.2D, speed)));
      AdaptApi.scheduler().runEntity(player, () -> MotionLedger.port().enter(player, AgilityMotionIds.KERNEL_WALL_JUMP,
          AgilityKernels.LATCHED, normal), travel);
      cue(player.location(), new FxCue(PickaxesDeclarations.CUE_SEAM_LINE, FxArgs.builder().vector("to", ore.position())
              .build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
          .line(Particles.CRIT, ore.x(), ore.y(), ore.z(), 10)
          .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.4F));
      return Outcome.lasting(player, getConfig().holdTicks);
    }
    player.setVelocity(toward.normalize().multiply(speed).add(0D, getConfig().lift, 0D));
    player.setFallDistance(0F);
    player.addEffect(EffectInstance.of(SLOW_FALLING, Math.max(1, getConfig().holdTicks), 0).withParticles(false));
    fx(player.location(), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player)
        .line(Particles.CRIT, ore.x(), ore.y(), ore.z(), 10)
        .sound(Sounds.ITEM_TRIDENT_RIPTIDE_1, 0.5F, 1.4F);
    return Outcome.lasting(player, getConfig().holdTicks);
  }

  @ConfigDescription("Ore Chisel's right click on a far ore pulls you up to it and holds you against the face.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks to the ore you can leap at levels 1, 2 and 3.", impact = "Higher values reach higher seams.")
    int[] reachByLevel = {5, 7, 9};
    @ConfigDoc(value = "Blocks within which an ore counts as in reach and is left to Ore Chisel alone.", impact = "Higher values leap only at farther ores.")
    double nearReach = 3D;
    @ConfigDoc(value = "Pull speed per block of distance.", impact = "Higher values pull you in faster.")
    double speedPerBlock = 0.25D;
    @ConfigDoc(value = "Highest pull speed.", impact = "Higher values allow faster long leaps.")
    double maxSpeed = 2D;
    @ConfigDoc(value = "Extra upward speed so the pull clears the floor.", impact = "Higher values arc the leap higher.")
    double lift = 0.2D;
    @ConfigDoc(value = "Ticks you hang at the face on arrival.", impact = "Higher values give more time to chisel the seam.")
    int holdTicks = 40;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
