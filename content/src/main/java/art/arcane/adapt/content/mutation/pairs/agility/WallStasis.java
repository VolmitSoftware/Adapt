package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.world.TimePort;
import java.util.ArrayList;
import java.util.List;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.TemporalFreezeRegistry;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.event.world.ChunkEntitiesEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Chronos, first ability: while you hang latched on a wall, projectiles near you stop in the air as in
 * a Stasis Field, and fly on when you let go.
 */
public final class WallStasis extends PairAbility<WallStasis.Config> {
  private static final Id CUE_STASIS = Id.adapt("agility/wall_stasis");
  private static final Id CUE_CLOCK = Id.adapt("agility/stasis_clock");
  private final AgilityMoves.LatchSpotter latches = new AgilityMoves.LatchSpotter(
      this, this::watchesLatch, this::onLatch);
  private final Map<UUID, Stasis> holding = new ConcurrentHashMap<>();

  public WallStasis(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobblestone_wall"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().holdTicksByLevel, level) * 50L, 0), 2);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(PlayerToggleSneakEvent e) {
    latches.before(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void after(PlayerToggleSneakEvent e) {
    latches.after(e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Stasis stasis = holding.get(e.player().uuid());
    if (stasis != null) {
      stasis.release();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ChunkEntitiesEvent e) {
    TemporalFreezeRegistry.thaw(e);
  }

  @Override
  public void unregister() {
    for (Stasis stasis : new ArrayList<>(holding.values())) {
      stasis.release();
    }
    super.unregister();
  }

  private boolean watchesLatch(PlayerRef player) {
    return getActiveLevel(player) > 0;
  }

  private void onLatch(PlayerRef player) {
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int ticks = (int) byLevel(getConfig().holdTicksByLevel, use.level());
    Stasis stasis = new Stasis(player, byLevel(getConfig().radiusByLevel, use.level()), ticks);
    Stasis before = holding.put(player.uuid(), stasis);
    if (before != null) {
      before.release();
    }
    stasis.step();
    cue(player.location(), AgilityMoves.cue(CUE_STASIS, this), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> {
      double radius = byLevel(getConfig().radiusByLevel, use.level());
      Looks.waveRig(this, player.location().add(0D, 1D, 0D), 0.4D, radius, 12, Rgb.of(0xE8C878), FxKind.AESTHETIC, player);
      fx.sound(Sounds.BLOCK_BEACON_ACTIVATE, 0.4F, 1.8F);
    });
    return Outcome.lasting(player, ticks);
  }

  /** Holds the projectiles near a latched player still, then lets them fly on. */
  private final class Stasis {
    private final PlayerRef player;
    private final double radius;
    private final Map<UUID, Frozen> frozen = new HashMap<>();
    private final List<ProjectileRef> scaled = new ArrayList<>();
    private int ticksLeft;

    private Stasis(PlayerRef player, double radius, int ticks) {
      this.player = player;
      this.radius = radius;
      this.ticksLeft = ticks;
    }

    private void step() {
      if (!player.isOnline() || !AgilityMoves.latched(player) || ticksLeft-- <= 0) {
        release();
        return;
      }
      for (EntityRef nearby : player.nearbyEntities(radius, radius, radius)) {
        if (nearby instanceof ProjectileRef shot && !shot.isInBlock() && !frozen.containsKey(shot.uuid())
            && frozen.size() < getConfig().maxProjectiles && shot.velocity().lengthSquared() > 1.0E-4D) {
          if (TimePort.current().scale(shot, 0.0D, Math.max(1, ticksLeft + 1))) {
            scaled.add(shot);
            cue(shot, AgilityMoves.cue(CUE_CLOCK, WallStasis.this), FxPriority.TRAIL, FxKind.AESTHETIC, player, (FxEmitter fx) -> { });
            frozen.put(shot.uuid(), new Frozen(shot, shot.velocity(), shot.hasGravity(), true));
            continue;
          }
          frozen.put(shot.uuid(), new Frozen(shot, shot.velocity(), shot.hasGravity(), false));
          TemporalFreezeRegistry.stamp(shot, shot.hasGravity());
          shot.setGravity(false);
        }
      }
      for (Frozen held : frozen.values()) {
        if (!held.ticked()) {
          held.shot().setVelocity(Vec3.ZERO);
        }
      }
      AdaptApi.scheduler().runEntity(player, this::step, 1L, this::release);
    }

    /** Lets every held shot fly on; runs when the hold ends, the player leaves or their tasks retire, or Adapt stops. */
    private void release() {
      holding.remove(player.uuid(), this);
      List<ProjectileRef> ticked = new ArrayList<>(scaled);
      List<Frozen> held = new ArrayList<>(frozen.values());
      scaled.clear();
      frozen.clear();
      for (ProjectileRef shot : ticked) {
        onShot(shot, () -> TimePort.current().clear(shot));
      }
      for (Frozen shot : held) {
        if (!shot.ticked()) {
          onShot(shot.shot(), () -> {
            if (shot.shot().isValid()) {
              TemporalFreezeRegistry.unstamp(shot.shot());
              shot.shot().setGravity(shot.gravity());
              shot.shot().setVelocity(shot.velocity());
            }
          });
        }
      }
    }

    private void onShot(ProjectileRef shot, Runnable action) {
      if (AdaptApi.scheduler().owns(shot)) {
        action.run();
      } else {
        AdaptApi.scheduler().runEntity(shot, action);
      }
    }
  }

  private record Frozen(ProjectileRef shot, Vec3 velocity, boolean gravity, boolean ticked) {
  }

  @ConfigDescription("Projectiles near you stop while you hang on a wall, and fly on when you let go.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Radius of the stasis at levels 1, 2 and 3, in blocks.", impact = "Higher values stop shots further away.")
    double[] radiusByLevel = {6D, 8D, 10D};
    @ConfigDoc(value = "Longest the stasis holds at levels 1, 2 and 3, in ticks.", impact = "Higher values hold shots longer.")
    long[] holdTicksByLevel = {80L, 120L, 160L};
    @ConfigDoc(value = "Most projectiles one stasis holds.", impact = "Higher values stop bigger volleys.")
    int maxProjectiles = 16;

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 13_000L, 10_000L};
    }
  }
}
