package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Nether, second ability: running at most of Slipstream's top speed leaves a burning wake on the ground.
 * A creature that steps into it takes fire damage once and burns for Brimstone's time; it can be caught again only
 * after a pause. No fire blocks are placed.
 */
public final class EmberWake extends PairAbility<EmberWake.Config> {
  private static final Id CUE = Id.adapt("agility/ember_wake");
  private static final int PRUNE_AT = 256;
  private final Map<UUID, Wake> wakes = playerState();
  private final Map<UUID, Long> touchedAt = new ConcurrentHashMap<>();

  private record Point(Loc at, long until) {
  }

  /** One runner's live wake and the pulse that burns what stands in it. */
  private static final class Wake {
    private final Deque<Point> points = new ArrayDeque<>();
    private @Nullable TaskHandle pulse;
    private @Nullable Loc last;
    private int laid;
  }

  public EmberWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(Slipstream.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damageByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().lifeTicksByLevel, level) * 50L, 0), 2);
    statLore(v, Format.pc(getConfig().runShare, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting() || !player.isOnGround() || !e.from().sameWorld(e.to())) {
      return;
    }
    int level = getActiveLevel(player);
    if (level <= 0 || AgilityMoves.runProgress(player) < getConfig().runShare) {
      return;
    }
    Wake wake = wakes.computeIfAbsent(player.uuid(), (UUID id) -> new Wake());
    Loc at = e.to();
    if (wake.last != null && wake.last.sameWorld(at) && wake.last.distance(at) < getConfig().spacing) {
      return;
    }
    if (wake.last != null && !wake.last.sameWorld(at)) {
      wake.points.clear();
    }
    int life = byLevel(getConfig().lifeTicksByLevel, level);
    wake.points.addLast(new Point(at, AgilityMoves.now() + life));
    while (wake.points.size() > getConfig().maxPoints) {
      wake.points.removeFirst();
    }
    wake.last = at;
    if (wake.laid++ % getConfig().cueEvery == 0) {
      draw(player, at, life);
    }
    if (wake.pulse == null) {
      UUID id = player.uuid();
      wake.pulse = AdaptApi.scheduler().repeatEntity(player, () -> pulse(player, wake), getConfig().pulseTicks,
          getConfig().pulseTicks, () -> wakes.remove(id));
    }
  }

  /** Drops spent points and burns each creature standing on a live one. */
  private void pulse(PlayerRef player, Wake wake) {
    long now = AgilityMoves.now();
    wake.points.removeIf((Point point) -> point.until() <= now);
    if (wake.points.isEmpty() || !player.isOnline()) {
      if (wake.pulse != null) {
        wake.pulse.cancel();
      }
      wake.pulse = null;
      wake.last = null;
      return;
    }
    double reach = getConfig().touchRadius;
    List<LivingRef> caught = new ArrayList<>();
    for (Point point : new ArrayList<>(wake.points)) {
      Box around = Box.around(point.at().position(), reach, getConfig().touchHeight, reach);
      for (EntityRef entity : point.at().world().entitiesIn(around, (EntityRef candidate) -> candidate instanceof LivingRef)) {
        LivingRef living = (LivingRef) entity;
        if (!living.uuid().equals(player.uuid()) && !living.isDead() && !living.fireImmune() && !caught.contains(living)
            && due(living, now)) {
          caught.add(living);
        }
      }
    }
    for (LivingRef living : caught) {
      fire(player, living, living.location(), false);
    }
  }

  private boolean due(LivingRef target, long now) {
    Long at = touchedAt.get(target.uuid());
    return at == null || now - at >= getConfig().perTargetTicks;
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || target.fireImmune() || !TargetRules.harmable(this, player, target)
        || getActiveDamageLevel(player, target) <= 0) {
      return Outcome.MISSED;
    }
    long now = AgilityMoves.now();
    touchedAt.put(target.uuid(), now);
    if (touchedAt.size() > PRUNE_AT) {
      touchedAt.values().removeIf((Long at) -> now - at >= getConfig().perTargetTicks);
    }
    AbilityDamage.deal(target, byLevel(getConfig().damageByLevel, use.level()), player);
    AgilityNetherFire.ignite(player, target);
    addStat(player, "agility.ember-wake.burns", 1);
    return Outcome.QUIET;
  }

  /** A crust patch cooling on the ground where the runner stepped, with a few embers and a crackle. */
  private void draw(PlayerRef player, Loc at, int life) {
    cue(at, new FxCue(CUE, AgilityMoves.args(this).integer("life", life)
        .color("ember", SkillMaterial.NETHER_EMBER).build()), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.SMALL_FLAME, getConfig().plainFlames, 0D, 0.05D, 0D, 0.25D, 0.01D)
            .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.3F, 1.2F));
  }

  @ConfigDescription("Running near top speed leaves a short burning wake that sets creatures stepping in it on fire.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks each stretch of the wake burns at levels 1, 2 and 3.", impact = "Higher values leave a longer trail.")
    int[] lifeTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Fire damage a creature takes stepping into the wake at levels 1, 2 and 3.", impact = "Higher values hurt pursuers more.")
    double[] damageByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Share of Slipstream's top speed you must be running at, from 0 to 1.", impact = "Lower values lay the wake at slower runs.")
    double runShare = 0.6D;
    @ConfigDoc(value = "Most live points in one runner's wake.", impact = "Higher values keep longer trails at a higher cost.")
    int maxPoints = 40;
    @ConfigDoc(value = "Blocks between two points of the wake.", impact = "Lower values leave a denser trail.")
    double spacing = 0.6D;
    @ConfigDoc(value = "How close to a point a creature must stand to be caught, in blocks.", impact = "Higher values make the wake wider.")
    double touchRadius = 0.8D;
    @ConfigDoc(value = "How far above or below a point a creature is still caught, in blocks.", impact = "Higher values catch creatures on slopes.")
    double touchHeight = 1D;
    @ConfigDoc(value = "Ticks between checks of the wake.", impact = "Lower values react faster at a higher cost.")
    long pulseTicks = 5L;
    @ConfigDoc(value = "Ticks before the same creature can be caught again.", impact = "Lower values let the wake hit a chaser more often.")
    long perTargetTicks = 40L;
    @ConfigDoc(value = "Points laid between two drawn patches of the wake.", impact = "Lower values draw a denser trail.")
    int cueEvery = 2;
    @ConfigDoc(value = "Flame specks per patch on plain clients.", impact = "Higher values draw a brighter trail.")
    int plainFlames = 2;
  }
}
