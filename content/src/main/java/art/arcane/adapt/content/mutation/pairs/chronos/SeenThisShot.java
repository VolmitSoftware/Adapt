package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.MarkPort;
import art.arcane.adapt.api.viewer.MarkStyle;
import art.arcane.adapt.content.adaptation.chronos.ChronosDejaVu;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chronos leading Ranged, third ability: Deja Vu learns arrows. Each repeat hit from the same shooter makes its next
 * shots crawl as they near you, so you can step out of them.
 */
public final class SeenThisShot extends PairAbility<SeenThisShot.Config> {
  private static final int CRAWL_TICKS = 30;
  private static final Id CUE = Id.adapt("chronos/seen_this_shot");
  private static final String MARKS = "chronos/seen_this_shot";
  private static final Rgb AFTERIMAGE = new Rgb(200, 220, 255);

  private final Map<UUID, Map<UUID, Memory>> learned = new ConcurrentHashMap<>();
  private final Map<UUID, Incoming> incoming = new ConcurrentHashMap<>();

  public SeenThisShot(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("arrow"));
    requires(ChronosDejaVu.ID);
    setInterval(50);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().slowPerRepeatByLevel, level), 0), 1);
    statLore(v, getConfig().maxRepeats, 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.entity() instanceof PlayerRef player) || !(e.damager() instanceof ProjectileRef shot)
        || shot.shooter() == null || getActiveLevel(player) <= 0 || !dejaVu(player)) {
      return;
    }
    long now = System.currentTimeMillis();
    Map<UUID, Memory> shooters = learned.computeIfAbsent(player.uuid(), (UUID unused) -> new ConcurrentHashMap<>());
    shooters.values().removeIf((Memory memory) -> now - memory.at() > getConfig().memoryMillis);
    if (shooters.size() < getConfig().maxShooters || shooters.containsKey(shot.shooter().uuid())) {
      Loc from = shot.shooter().location().add(0D, shot.shooter().height() * 0.8D, 0D);
      Loc hit = shot.location();
      shooters.merge(shot.shooter().uuid(), new Memory(0, now, from, hit),
          (Memory old, Memory fresh) -> new Memory(Math.min(getConfig().maxRepeats, old.repeats() + 1), now, from, hit));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef shot = e.projectile();
    if (e.isCancelled() || shot.shooter() == null || learned.isEmpty() || incoming.size() >= getConfig().maxTracked) {
      return;
    }
    UUID shooter = shot.shooter().uuid();
    for (Map.Entry<UUID, Map<UUID, Memory>> entry : learned.entrySet()) {
      Memory memory = entry.getValue().get(shooter);
      if (memory != null && memory.repeats() > 0) {
        incoming.put(shot.uuid(), new Incoming(shot, entry.getKey(), memory.repeats(), System.currentTimeMillis(),
            memory.from(), memory.hit()));
        return;
      }
    }
  }

  @Override
  public void onTick() {
    if (incoming.isEmpty()) {
      return;
    }
    long now = System.currentTimeMillis();
    for (Incoming shot : incoming.values()) {
      PlayerRef target = AdaptApi.platform().host().player(shot.target());
      if (target == null || !shot.projectile().isValid() || now - shot.at() > getConfig().flightMillis) {
        incoming.remove(shot.projectile().uuid());
        continue;
      }
      AdaptApi.scheduler().runEntity(shot.projectile(), () -> approach(shot, target));
    }
  }

  private void approach(Incoming shot, PlayerRef target) {
    Loc at = shot.projectile().location();
    double reach = getConfig().slowRadius;
    if (at.sameWorld(target.location()) && at.distanceSquared(target.location()) <= reach * reach
        && incoming.remove(shot.projectile().uuid(), shot)) {
      fire(target, null, at, false, shot);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Incoming shot = context(Incoming.class);
    if (shot == null || !shot.projectile().isValid()) {
      return Outcome.MISSED;
    }
    double slow = Math.min(getConfig().maxSlow, byLevel(getConfig().slowPerRepeatByLevel, use.level()) * shot.repeats());
    EntityRef projectile = shot.projectile();
    if (!ChronosFidelity.hasten(projectile, Math.max(0.05D, 1D - slow), CRAWL_TICKS)) {
      projectile.setVelocity(projectile.velocity().multiply(1D - slow));
    }
    cue(projectile.location(), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.END_ROD, 3, 0.05D, 0.05D, 0.05D, 0.01D, 0D));
    if (shot.from().sameWorld(shot.hit())) {
      MarkPort marks = MarkPort.current();
      if (marks.renders(use.player())) {
        marks.line(MARKS, "seen-" + shot.projectile().uuid(), use.player(), shot.from(), shot.hit(),
            MarkStyle.outline(AFTERIMAGE), CRAWL_TICKS);
      }
    }
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    learned.remove(e.player().uuid());
  }

  private static boolean dejaVu(PlayerRef player) {
    ChronosDejaVu dejaVu = PairAbility.owned(ChronosDejaVu.ID, ChronosDejaVu.class);
    return dejaVu != null && dejaVu.isEnabled() && dejaVu.getActiveLevel(player) > 0;
  }

  /** How often a shooter has hit, when last, and the line of that last hit (from the shooter to where it struck). */
  private record Memory(int repeats, long at, Loc from, Loc hit) {
  }

  private record Incoming(ProjectileRef projectile, UUID target, int repeats, long at, Loc from, Loc hit) {
  }

  @ConfigDescription("Deja Vu learns the shooters that hit you, and their next shots slow down as they near you.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much slower a learned shot gets per repeat at levels 1, 2 and 3.", impact = "Higher values make learned shots crawl more.")
    double[] slowPerRepeatByLevel = {0.1D, 0.2D, 0.3D};
    @ConfigDoc(value = "Most repeats a shooter is remembered for.", impact = "Higher values let the slow build further.")
    int maxRepeats = 3;
    @ConfigDoc(value = "Largest share of speed a shot can lose.", impact = "Higher values can nearly stop a shot.")
    double maxSlow = 0.9D;
    @ConfigDoc(value = "How long a shooter is remembered after its last hit, in milliseconds.", impact = "Higher values keep the lesson longer.")
    long memoryMillis = 60_000L;
    @ConfigDoc(value = "Distance from you at which a learned shot slows, in blocks.", impact = "Higher values slow shots earlier.")
    double slowRadius = 6D;
    @ConfigDoc(value = "Most shooters remembered per player.", impact = "Higher values remember more shooters at a small memory cost.")
    int maxShooters = 16;
    @ConfigDoc(value = "Most learned shots in flight followed at once.", impact = "Higher values follow more shots but cost more per tick.")
    int maxTracked = 64;
    @ConfigDoc(value = "How long a learned shot is followed after launch, in milliseconds.", impact = "Higher values follow slower, longer shots.")
    long flightMillis = 5_000L;
  }
}
