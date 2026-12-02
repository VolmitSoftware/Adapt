package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.Thrown;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.nether.NetherSkullToss;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Discovery, third ability: a wither skull you throw curves gently toward a creature you studied with
 * Insight in the last few seconds: one you looked over by clicking it, or the one in your sights as you throw.
 */
public final class SkullSeek extends PairAbility<SkullSeek.Config> {
  private static final Rgb SOUL_OUTLINE = Rgb.of(0x5FD3E0);
  private final Map<UUID, Study> studies = new ConcurrentHashMap<>();
  private Subscription studyKey = Subscription.NONE;

  public SkullSeek(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    NetherSkullToss.onThrow(getClass().getName(), (PlayerRef player, Thrown skull) -> {
      int level = getActiveLevel(player);
      if (level <= 0) {
        return;
      }
      LivingRef target = sighted(player);
      if (target == null) {
        target = studied(player, byLevel(getConfig().studyMillisByLevel, level));
      }
      if (target != null) {
        studies.put(player.uuid(), new Study(target, System.currentTimeMillis()));
        fire(player, target, target.location(), false, skull);
      }
    });
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().studyMillisByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    studyKey = BindingRoute.on(this, NetherDeclarations.Bindings.SKULL_STUDY, (PlayerRef player) -> {
      LivingRef target = getActiveLevel(player) > 0 ? sighted(player) : null;
      if (target != null) {
        studies.put(player.uuid(), new Study(target, System.currentTimeMillis()));
      }
    });
  }

  @Override
  public void unregister() {
    studyKey.cancel();
    studyKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEntityEvent e) {
    if (!BindingRoute.vanilla(e.player(), NetherDeclarations.Bindings.SKULL_STUDY)) {
      return;
    }
    if (e.clicked() instanceof LivingRef living && !(living instanceof PlayerRef) && getActiveLevel(e.player()) > 0) {
      studies.put(e.player().uuid(), new Study(living, System.currentTimeMillis()));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    PlayerRef player = NetherKit.skullThrower(e.projectile());
    if (e.isCancelled() || player == null) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0) {
      return;
    }
    LivingRef target = sighted(player);
    if (target == null) {
      target = studied(player, byLevel(getConfig().studyMillisByLevel, level));
    }
    if (target != null) {
      studies.put(player.uuid(), new Study(target, System.currentTimeMillis()));
      fire(player, target, target.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    studies.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    Thrown real = context(Thrown.class);
    if (real != null && target != null) {
      SkullSteer.steer(real.entity(), target, getConfig().turn, getConfig().seekTicks);
      if (MarkPort.current().renders(use.player())) {
        MarkPort.current().entity("nether/skull_seek", target.uuid().toString(), use.player(), target,
            MarkStyle.outline(SOUL_OUTLINE).seenThroughWalls(), getConfig().seekTicks);
      }
      return Outcome.INSTANT;
    }
    ProjectileLaunchEvent e = context(ProjectileLaunchEvent.class);
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    SkullSteer.steer(e.projectile(), target, getConfig().turn, getConfig().seekTicks);
    return Outcome.INSTANT;
  }

  private @Nullable LivingRef sighted(PlayerRef player) {
    EntityRef seen = player.world().rayTraceEntity(player.eyeLocation().position(), player.eyeLocation().direction(),
        getConfig().sightRange, 0.5D, (EntityRef entity) -> entity instanceof LivingRef && !(entity instanceof PlayerRef));
    return seen instanceof LivingRef living ? living : null;
  }

  private @Nullable LivingRef studied(PlayerRef player, long keepMillis) {
    Study study = studies.get(player.uuid());
    if (study == null || System.currentTimeMillis() - study.at() > keepMillis || !study.target().isValid()
        || study.target().isDead()) {
      return null;
    }
    return study.target();
  }

  private record Study(LivingRef target, long at) {
  }

  @ConfigDescription("Thrown wither skulls curve toward a creature you studied with Insight a moment ago.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a study is kept, in milliseconds, at levels 1, 2 and 3.", impact = "Higher values let you study first and throw later.")
    long[] studyMillisByLevel = {5000L, 8000L, 12_000L};
    @ConfigDoc(value = "How far a creature in your sights counts as studied when you throw, in blocks.", impact = "Higher values pick targets further away.")
    double sightRange = 32D;
    @ConfigDoc(value = "How sharply the skull turns each step, from 0 to 1.", impact = "Higher values home harder; the turn is meant to stay mild.")
    double turn = 0.12D;
    @ConfigDoc(value = "How long the skull keeps turning, in ticks.", impact = "Higher values follow targets further.")
    int seekTicks = 60;
  }
}
