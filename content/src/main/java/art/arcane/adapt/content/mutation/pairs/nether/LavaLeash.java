package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.api.world.SurfacePort;
import art.arcane.adapt.api.world.SurfaceSpec;
import art.arcane.adapt.content.adaptation.nether.NetherBlazeLeech;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Taming, second ability: Lava Walker carries your pets with you. Pets close behind follow you across
 * lava without sinking or burning.
 */
public final class LavaLeash extends PairAbility<LavaLeash.Config> {
  private static final Id SURFACE = Id.adapt("nether/lava_leash");
  private final Map<UUID, Long> leashed = new ConcurrentHashMap<>();

  public LavaLeash(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lead"));
    requires(Hellwalker.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().petsByLevel, level), 1);
    statLore(v, Format.f(getConfig().range, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (e.changedPosition() && getActiveLevel(player) > 0 && NetherKit.striding(player)) {
      fire(player, null, player.location(), false);
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (leashed.isEmpty() || e.isCancelled() || !NetherBlazeLeech.isFireDamage(e)) {
      return;
    }
    Long until = leashed.get(e.entity().uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      leashed.remove(e.entity().uuid());
      return;
    }
    e.setCancelled(true);
    e.entity().setFireTicks(0);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int limit = byLevel(getConfig().petsByLevel, use.level());
    double range = getConfig().range;
    long until = System.currentTimeMillis() + getConfig().leashMillis;
    int carried = 0;
    for (EntityRef nearby : player.nearbyEntities(range, range, range)) {
      if (carried >= limit) {
        break;
      }
      if (!(nearby instanceof LivingRef pet) || !player.uuid().equals(pet.tameOwner()) || pet.isDead()) {
        continue;
      }
      leashed.put(pet.uuid(), until);
      pet.setFireTicks(0);
      cue(pet.location(), new FxCue(NetherDeclarations.Cues.LAVA_LEASH, FxArgs.builder()
              .entity("pet", pet.uuid()).entity("owner", player.uuid()).integer("ticks", (int) (getConfig().leashMillis / 50L))
              .build()), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
          .particle(Particles.LAVA, 1, 0D, 0.05D, 0D, 0.1D, 0.0D)
          .particle(Particles.SMOKE, 1, 0D, 0.1D, 0D, 0.1D, 0.01D));
      if (walk(player, pet)) {
        carried++;
        continue;
      }
      Vec3 pull = player.location().position().subtract(pet.location().position());
      if (pull.lengthSquared() > 1.0E-6D) {
        pet.setVelocity(pull.normalize().multiply(getConfig().pull).withY(getConfig().lift));
      }
      carried++;
    }
    if (carried <= 0) {
      return Outcome.MISSED;
    }
    cue(player.location(), new FxCue(NetherDeclarations.Cues.LEASH_PULL, FxArgs.builder()
            .vector("direction", player.location().direction()).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 2, 0.3D));
    return Outcome.INSTANT;
  }

  private boolean walk(PlayerRef player, LivingRef pet) {
    SurfacePort port = SurfacePort.current();
    if (!port.available() || !(pet instanceof MobRef mob)) {
      return false;
    }
    int ticks = (int) Math.max(1L, getConfig().leashMillis / 50L);
    if (port.grantEntity(pet, new SurfaceSpec(SURFACE, SurfaceSpec.Medium.LAVA, 1.5D, ticks)).isEmpty()) {
      return false;
    }
    Vec3 back = player.location().direction().withY(0D);
    Loc behind = back.lengthSquared() < 1.0E-6D ? player.location()
        : player.location().add(back.normalize().multiply(-1.5D));
    mob.pathTo(behind, getConfig().followSpeed);
    return true;
  }

  @ConfigDescription("Your nearby pets follow you across lava without sinking or burning.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most pets carried, at levels 1, 2 and 3.", impact = "Higher values bring more of your pack.")
    int[] petsByLevel = {2, 3, 5};
    @ConfigDoc(value = "How near your pets must be, in blocks.", impact = "Higher values carry pets further behind.")
    double range = 4D;
    @ConfigDoc(value = "How long a carried pet stays safe from the lava after the last step, in milliseconds.", impact = "Higher values cover longer gaps.")
    long leashMillis = 2000L;
    @ConfigDoc(value = "Walking speed of a pet following you over lava, where pets can walk on it.", impact = "Higher values keep pets on your heels.")
    double followSpeed = 1.2D;
    @ConfigDoc(value = "Speed pulling a pet toward you.", impact = "Higher values keep pets closer.")
    double pull = 0.4D;
    @ConfigDoc(value = "Upward speed that keeps a pet on the lava surface.", impact = "Higher values lift pets more.")
    double lift = 0.2D;

    public Config() {
      cooldownMillisByLevel = new long[]{1000L, 1000L, 1000L};
    }
  }
}
