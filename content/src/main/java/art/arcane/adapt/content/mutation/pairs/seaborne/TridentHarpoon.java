package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.atomic.AtomicReference;

/** Seaborne leading Hunter, first ability: a thrown trident hooks what it hits and drags it toward you on recall. */
public final class TridentHarpoon extends PairAbility<TridentHarpoon.Config> {
  private static final Id BOBBER_RETRIEVE = Id.minecraft("entity.fishing_bobber.retrieve");
  private static final ParticleSpec BLOOD = Particles.dust(Rgb.of(0x8A1E1E), 0.8F);

  public TridentHarpoon(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().blocksByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || target instanceof PlayerRef
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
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
    double blocks = byLevel(getConfig().blocksByLevel, use.level());
    Fx.cue(this, target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(SeaborneDeclarations.Cues.HARPOON,
            FxArgs.builder().entity("from", player.uuid()).entity("to", target.uuid())
                .integer("ticks", getConfig().recallTicks).number("height", target.height()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.sound(BOBBER_RETRIEVE, 0.4F, 0.7F));
    if (target.isInWater()) {
      trail(player, target);
    }
    AdaptApi.scheduler().runEntity(target, () -> drag(player, target, blocks), getConfig().recallTicks);
    return Outcome.INSTANT;
  }

  private void drag(PlayerRef player, LivingRef target, double blocks) {
    if (!player.isOnline() || target.isDead() || !target.isValid() || !target.location().sameWorld(player.location())) {
      return;
    }
    Vec3 toward = player.location().position().subtract(target.location().position()).withY(0D);
    double reach = Math.min(blocks, Math.max(0D, toward.length() - 1.5D));
    if (reach <= 0D) {
      return;
    }
    Vec3 pull = toward.normalize().multiply(Math.min(getConfig().maxSpeed, reach * getConfig().speedPerBlock))
        .withY(getConfig().lift);
    target.setVelocity(pull);
    Fx.cue(this, target, new FxCue(SeaborneDeclarations.Cues.HARPOON_REEL, FxArgs.builder().entity("source", player.uuid())
        .number("height", target.height()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> {
      Looks.tetherRig(this, target.location().add(0D, target.height() * 0.5D, 0D), player.location().add(0D, 1D, 0D), 10,
          new Rgb(200, 200, 190), FxKind.AESTHETIC, player);
      fallback.sound(Sounds.ITEM_TRIDENT_RETURN, 0.5F, 0.8F);
    });
  }

  /**
   * The blood wisp behind a creature hooked in water, seen only by the thrower: their own attached cue, else owner-only
   * dust; it ends after the trail ticks or when the creature dies.
   */
  private void trail(PlayerRef player, LivingRef target) {
    int ticks = getConfig().trailTicks;
    FxAttach trail = Fx.attachOwn(this, player, new FxCue(SeaborneDeclarations.Cues.HARPOON_TRAIL, FxArgs.builder()
        .entity("target", target.uuid()).integer("ticks", ticks).number("height", target.height()).build()), FxKind.AESTHETIC);
    if (!trail.active()) {
      FxTimeline.follow(this, target, FxKind.AESTHETIC, player).duration(ticks).frame((FxEmitter fx, int tick, double progress) -> {
        if (tick % 10 == 0) {
          fx.only(player).particle(BLOOD, 1, 0D, target.height() * 0.5D, 0D, 0.1D, 0D);
        }
      }).start();
      return;
    }
    AtomicReference<TaskHandle> watch = new AtomicReference<>();
    Runnable stop = () -> {
      trail.end();
      TaskHandle handle = watch.get();
      if (handle != null) {
        handle.cancel();
      }
    };
    watch.set(AdaptApi.scheduler().repeatEntity(target, () -> {
      if (target.isDead()) {
        stop.run();
      }
    }, 10L, 10L, trail::end));
    if (!AdaptApi.scheduler().runEntity(player, stop, ticks)) {
      stop.run();
    }
  }

  @ConfigDescription("A thrown trident hooks what it hits and drags it toward you as it recalls; in water it also leaves a blood trail you can follow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks the hooked creature is dragged at levels 1, 2 and 3.", impact = "Higher values pull creatures closer.")
    double[] blocksByLevel = {4D, 6D, 9D};
    @ConfigDoc(value = "Ticks after the hit before the drag, as the trident recalls.", impact = "Higher values drag later.")
    int recallTicks = 8;
    @ConfigDoc(value = "Pull speed per block of drag, in blocks per tick.", impact = "Higher values pull harder.")
    double speedPerBlock = 0.22D;
    @ConfigDoc(value = "Fastest pull in blocks per tick.", impact = "Lower values keep pulls gentle.")
    double maxSpeed = 1.4D;
    @ConfigDoc(value = "Upward lift of the pull.", impact = "Higher values lift creatures off the ground.")
    double lift = 0.3D;
    @ConfigDoc(value = "Ticks a creature hooked in water leaves a blood trail only you see.", impact = "Higher values keep the mark longer.")
    int trailTicks = 200;
  }
}
