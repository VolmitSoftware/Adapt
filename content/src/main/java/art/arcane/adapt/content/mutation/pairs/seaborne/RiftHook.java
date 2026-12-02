package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.rift.RiftDoorway;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerFishEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.concurrent.atomic.AtomicBoolean;

/** Seaborne leading Rift, first ability: a mob you reel in on your hook teleports to your side. */
public final class RiftHook extends PairAbility<RiftHook.Config> {
  public RiftHook(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chorus_fruit"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxHealthByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerFishEvent e) {
    PlayerRef player = e.player();
    int level = getActiveLevel(player);
    if (e.state() != PlayerFishEvent.State.CAUGHT_ENTITY || level <= 0 || !(e.caught() instanceof LivingRef target)
        || target instanceof PlayerRef || target.maxHealth() > byLevel(getConfig().maxHealthByLevel, level)
        || !canDamageTarget(player, target)) {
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
    Vec3 side = player.location().direction().withY(0D);
    Vec3 offset = side.lengthSquared() < 1.0E-4D ? new Vec3(1.5D, 0D, 0D) : side.normalize().multiply(1.5D);
    Loc beside = player.location().add(offset);
    if (RiftDoorway.available() && doorway(player, target, beside)) {
      return Outcome.INSTANT;
    }
    cue(target.location().add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.RIFT_HOOK, FxArgs.builder()
            .vector("exit", beside.position()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.PORTAL, 20, 0D, 0D, 0D, 0.5D, 0.2D));
    target.teleport(beside, TeleportCause.PLUGIN);
    target.setVelocity(Vec3.ZERO);
    cue(beside.add(0D, 1D, 0D), new FxCue(SeaborneDeclarations.Cues.RIFT_EXIT, FxArgs.builder().vector("direction", player.eyeLocation().direction()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
        .particle(Particles.REVERSE_PORTAL, 20, 0D, 0D, 0D, 0.5D, 0.1D)
        .sound(Sounds.ENTITY_ENDERMAN_TELEPORT, 0.7F, 1.4F));
    return Outcome.INSTANT;
  }

  private boolean doorway(PlayerRef player, LivingRef target, Loc beside) {
    Vec3 toward = player.location().position().subtract(target.location().position()).withY(0D);
    Vec3 step = toward.lengthSquared() < 1.0E-4D ? Vec3.ZERO : toward.normalize().multiply(1.2D);
    Loc near = target.location().add(step);
    AtomicBoolean pulled = new AtomicBoolean();
    RiftDoorway doorway = RiftDoorway.open(player, near, beside, 1, getConfig().doorwayTicks,
        (EntityRef entity) -> entity.uuid().equals(target.uuid()) && pulled.compareAndSet(false, true),
        (PlayerRef caster) -> {
        },
        () -> {
          if (!pulled.get() && target.isValid() && !target.isDead()) {
            AdaptApi.scheduler().runEntity(target, () -> target.teleport(beside, TeleportCause.PLUGIN));
          }
        });
    return doorway != null;
  }

  @ConfigDescription("A mob you reel in on your hook is pulled through the rift to your side instead of being dragged.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most max health a hooked mob can have at levels 1, 2 and 3.", impact = "Higher values let bigger mobs be pulled.")
    double[] maxHealthByLevel = {20D, 40D, 60D};
    @ConfigDoc(value = "Ticks the rift stays open for the hooked mob to be pulled through, where rifts can stand.", impact = "Higher values give the line longer to pull the mob in.")
    int doorwayTicks = 20;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
