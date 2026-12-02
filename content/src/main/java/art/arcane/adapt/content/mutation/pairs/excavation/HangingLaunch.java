package art.arcane.adapt.content.mutation.pairs.excavation;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationFidelity;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Excavation leading Ranged, second ability: mobs Earth Mover throws hang at the top of the arc with Floaters'
 * levitation, so they make easy targets for your bow.
 */
public final class HangingLaunch extends PairAbility<HangingLaunch.Config> {
  private Subscription waveHook = Subscription.NONE;

  private static final Id LEVITATION = Id.minecraft("levitation");
  private static final long WAVE_MILLIS = 1500L;
  private final Launches launches = new Launches();
  private final Map<UUID, Wave> waves = new ConcurrentHashMap<>();

  private record Wave(long started, int hung) {
  }

  public HangingLaunch(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().hangTicksByLevel, level) * 50D, 1), 1);
    statLore(v, byLevel(getConfig().mobsByLevel, level), 2);
  }

  @Override
  protected void onRuntimeActivated() {
    waveHook = launches.follow(this);
  }

  @Override
  public void unregister() {
    waveHook.cancel();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH, ignoreCancelled = false)
  public void on(PlayerInteractEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      launches.watch(e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = launches.launcher(e);
    if (player != null && getActiveLevel(player) > 0) {
      fire(player, e.entity(), e.entity().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    launches.forget(e.player().uuid());
    waves.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    if (!(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    long now = System.currentTimeMillis();
    Wave wave = waves.get(use.player().uuid());
    if (wave == null || now - wave.started() > WAVE_MILLIS) {
      wave = new Wave(now, 0);
    }
    if (wave.hung() >= byLevel(getConfig().mobsByLevel, use.level())) {
      return Outcome.MISSED;
    }
    waves.put(use.player().uuid(), new Wave(wave.started(), wave.hung() + 1));
    int hang = byLevel(getConfig().hangTicksByLevel, use.level());
    AdaptApi.scheduler().runEntity(target, () -> {
      if (target.isValid() && !target.isDead()) {
        boolean registered = Declarations.registered();
        target.addEffect(EffectInstance.of(registered ? AdaptIds.Effects.SUSPENDED : LEVITATION, hang, 0));
        if (registered) {
          ExcavationFidelity.cue(this, target, "hanging_launch", FxArgs.builder().integer("ticks", hang).build(),
              FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter ignored) -> {
              });
        }
      }
    }, getConfig().apexTicks);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Mobs Earth Mover throws hang at the top of the arc, easy targets for your bow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks a thrown mob hangs at levels 1, 2 and 3.", impact = "Higher values keep mobs in the air longer.")
    int[] hangTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Most mobs of one wave that hang at levels 1, 2 and 3.", impact = "Higher values hang more of a crowd.")
    int[] mobsByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks after the launch the hang starts, near the top of the arc.", impact = "Lower values hang mobs lower.")
    int apexTicks = 6;
  }
}
