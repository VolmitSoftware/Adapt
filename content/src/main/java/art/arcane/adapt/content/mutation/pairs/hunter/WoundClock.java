package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.FrozenMoment;
import art.arcane.adapt.content.adaptation.hunter.HunterBigGameHunter;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.HunterRamp;
import art.arcane.adapt.content.adaptation.hunter.upgraded.ApexPredator;
import art.arcane.adapt.content.fx.PackScene;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Hunter leading Chronos, first ability: every creature you strike inside your own Frozen Moment field gains Apex
 * Predator stacks each second it stays there, on its own count, and keeps them for a while after; your hits in the
 * field add two stacks.
 */
public final class WoundClock extends PairAbility<WoundClock.Config> {
  private static final double PACK_REACH = 32D;
  private final Map<UUID, Map<UUID, Clock>> struck = playerState();
  final FrozenMoment.FieldListener field = new Field();
  private Subscription stepBonus = Subscription.NONE;

  public WoundClock(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(FrozenMoment.ID, ApexPredator.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    Config c = getConfig();
    statLore(v, c.stacksPerSecond, 1);
    statLore(v, c.bigGameStacksPerSecond, 2);
    statLore(v, c.hitStacksInField, 3);
    statLore(v, Format.duration(byLevel(c.holdAfterMillisByLevel, level), 0), 4);
  }

  @Override
  protected void onRuntimeActivated() {
    FrozenMoment.listen(getId(), field);
    stepBonus = ApexPredator.stepBonus(this::extraStacks);
  }

  @Override
  public void unregister() {
    stepBonus.cancel();
    FrozenMoment.listen(getId(), (PlayerRef owner, int level, Loc center, double radius, int ticks) -> {
    });
    struck.clear();
    super.unregister();
  }

  /** A hit on a creature inside your own field starts its clock; every clock is then re-stored on the ramp. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !HunterRamp.ramps(e)) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    ApexPredator apex = attack == null ? null : HunterKit.apex(attack.attacker());
    if (apex == null || !(attack.target() instanceof LivingRef target) || getActiveLevel(attack.attacker()) <= 0
        || !inOwnField(attack.attacker(), target)) {
      return;
    }
    PlayerRef player = attack.attacker();
    long now = System.currentTimeMillis();
    int live = apex.ramps.stacks(player.uuid(), target.uuid(), apex.getDecayMillis(), now);
    if (!(target instanceof PlayerRef) && live < getConfig().hitStacksInField) {
      live = HunterRamp.openAt(player, target, getConfig().hitStacksInField);
    }
    long until = now + holdMillis(player);
    Map<UUID, Clock> clocks = struck.computeIfAbsent(player.uuid(), (UUID ignored) -> new LinkedHashMap<>());
    synchronized (clocks) {
      Clock clock = clocks.get(target.uuid());
      if (clock == null) {
        while (clocks.size() >= Math.max(1, getConfig().maxTracked)) {
          Iterator<UUID> oldest = clocks.keySet().iterator();
          oldest.next();
          oldest.remove();
        }
        clock = new Clock(target instanceof PlayerRef);
        clocks.put(target.uuid(), clock);
      }
      clock.inField = true;
      clock.stacks = Math.max(clock.stacks, live);
      clock.until = until;
      for (Map.Entry<UUID, Clock> other : clocks.entrySet()) {
        if (!other.getKey().equals(target.uuid()) && other.getValue().stacks > 0 && other.getValue().until > now) {
          HunterRamp.remember(player, other.getKey(), other.getValue().stacks, other.getValue().until - now);
        }
      }
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Pulse pulse = context(Pulse.class);
    PlayerRef player = use.player();
    ApexPredator apex = HunterKit.apex(player);
    Map<UUID, Clock> clocks = struck.get(player.uuid());
    if (pulse == null || apex == null || clocks == null) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int cap = apex.getRampCap(apex.getActiveLevel(player));
    long now = System.currentTimeMillis();
    long until = now + c.pulseMillis + byLevel(c.holdAfterMillisByLevel, use.level());
    UUID current = apex.ramps.target(player.uuid(), Long.MAX_VALUE, now);
    Set<UUID> inside = new HashSet<>();
    for (LivingRef creature : pulse.inside()) {
      inside.add(creature.uuid());
    }
    List<LivingRef> grown = new ArrayList<>();
    synchronized (clocks) {
      clocks.values().removeIf((Clock clock) -> !clock.inField && clock.until <= now);
      for (LivingRef creature : pulse.inside()) {
        Clock clock = clocks.get(creature.uuid());
        if (clock == null || !clock.inField || creature.isDead()) {
          continue;
        }
        int step = HunterBigGameHunter.isLargeQuarry(creature) ? c.bigGameStacksPerSecond : c.stacksPerSecond;
        if (clock.player) {
          step = Math.max(0, Math.min(step, c.playerMaxStacks - clock.gained));
          clock.gained += step;
        }
        boolean held = creature.uuid().equals(current);
        int live = held ? apex.ramps.stacks(player.uuid(), creature.uuid(), apex.getDecayMillis(), now) : 0;
        int stacks = Math.min(cap, Math.max(clock.stacks, live) + step);
        clock.until = until;
        if (held) {
          apex.ramps.set(player.uuid(), creature.uuid(), stacks, now);
          HunterRamp.holdDecay(player, creature.uuid(), until);
          apex.reticle(player, creature, stacks);
        } else {
          HunterRamp.remember(player, creature.uuid(), stacks, until - now);
        }
        if (stacks > clock.stacks) {
          grown.add(creature);
        }
        clock.stacks = stacks;
      }
      for (Map.Entry<UUID, Clock> entry : clocks.entrySet()) {
        if (!inside.contains(entry.getKey())) {
          entry.getValue().inField = false;
        }
      }
    }
    for (int i = 0; i < grown.size(); i++) {
      LivingRef creature = grown.get(i);
      tick(player, creature, clocks.get(creature.uuid()), cap, i == 0);
    }
    return grown.isEmpty() ? Outcome.MISSED : Outcome.QUIET;
  }

  /** The field is gone: every clock keeps its stacks for the hold, then is forgotten. */
  void closed(PlayerRef owner) {
    Map<UUID, Clock> clocks = struck.remove(owner.uuid());
    if (clocks == null || getActiveLevel(owner) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    long hold = holdMillis(owner);
    ApexPredator apex = HunterKit.apex(owner);
    UUID current = apex == null ? null : apex.ramps.target(owner.uuid(), Long.MAX_VALUE, now);
    boolean any = false;
    synchronized (clocks) {
      for (Map.Entry<UUID, Clock> entry : clocks.entrySet()) {
        Clock clock = entry.getValue();
        if (clock.stacks <= 0 || (!clock.inField && clock.until <= now)) {
          continue;
        }
        any = true;
        if (entry.getKey().equals(current)) {
          HunterRamp.holdDecay(owner, entry.getKey(), now + hold);
        } else {
          HunterRamp.remember(owner, entry.getKey(), clock.stacks, hold);
        }
      }
    }
    if (any) {
      Loc at = owner.location().add(0D, 1D, 0D);
      cue(at, new FxCue(HunterPairCues.WOUND_CLOCK, FxArgs.builder().integer("phase", 1)
              .entity("viewer", owner.uuid()).integer("ticks", (int) (hold / 50L)).build()),
          FxPriority.TRANSITION, FxKind.AESTHETIC, owner, (FxEmitter emitter) -> emitter.only(owner)
              .ring(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 0.5D, 8, 0D)
              .sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.4F, 0.7F));
    }
  }

  /** One more stack for a hit on a non-player creature inside your own field, so the hit counts two. */
  int extraStacks(PlayerRef player, EntityRef target) {
    if (target instanceof PlayerRef || getActiveLevel(player) <= 0 || !inOwnField(player, target)) {
      return 0;
    }
    return Math.max(0, getConfig().hitStacksInField - 1);
  }

  private boolean inOwnField(PlayerRef player, EntityRef target) {
    FrozenMoment frozen = PairAbility.owned(FrozenMoment.ID, FrozenMoment.class);
    return frozen != null && frozen.isEnabled() && frozen.getActiveLevel(player) > 0
        && frozen.insideOwnField(player, target);
  }

  private long holdMillis(PlayerRef player) {
    return byLevel(getConfig().holdAfterMillisByLevel, Math.max(1, getActiveLevel(player)));
  }

  /** A blood-red clock hand sweeps once round the creature as its count ticks up; only the owner sees it. */
  private void tick(PlayerRef player, LivingRef creature, @Nullable Clock clock, int cap, boolean voiced) {
    int stacks = clock == null ? 0 : clock.stacks;
    Loc at = creature.location().add(0D, creature.height() * 0.5D, 0D);
    double radius = Math.max(0.5D, creature.width() * 0.5D + 0.3D);
    cue(at, new FxCue(HunterPairCues.WOUND_CLOCK, FxArgs.builder().integer("phase", 0).integer("stacks", stacks)
            .integer("cap", cap).number("radius", radius).flag("voice", voiced).entity("viewer", player.uuid()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
          emitter.only(player).arc(Particles.dust(SkillMaterial.HUNTER_BLOOD, 0.7F), radius, 6, 0D, Math.PI * 2D, 0D);
          if (voiced) {
            emitter.sound(Sounds.BLOCK_LEVER_CLICK, 0.35F, 1.6F);
          }
        });
    if (PackScene.viewerNear(at, PACK_REACH)) {
      PackScene scene = PackScene.open(this, at, PACK_REACH, 20, FxKind.AESTHETIC, player, 1D,
          (PlayerRef viewer) -> viewer.uuid().equals(player.uuid()));
      if (scene != null) {
        scene.part(PackLook.HOUR_HAND, SkillMaterial.HUNTER_BLOOD, new Vec3(0D, 0D, radius * 0.5D),
            new Vec3(0.3D, 0.3D, 0.3D), Quat.IDENTITY, Math.PI / 4D);
        scene.start(2, 2);
        scene.later(16, () -> scene.end(4, 1D));
      }
    }
  }

  private final class Field implements FrozenMoment.FieldListener {
    @Override
    public void opened(PlayerRef owner, int level, Loc center, double radius, int ticks) {
    }

    @Override
    public void tick(PlayerRef owner, Loc center, double radius, List<LivingRef> inside) {
      if (isEnabled() && getActiveLevel(owner) > 0 && struck.containsKey(owner.uuid())) {
        fire(owner, null, center, false, new Pulse(inside));
      }
    }

    @Override
    public void closed(PlayerRef owner) {
      WoundClock.this.closed(owner);
    }
  }

  private static final class Clock {
    private final boolean player;
    private int stacks;
    private int gained;
    private long until;
    private boolean inField;

    private Clock(boolean player) {
      this.player = player;
    }
  }

  private record Pulse(List<LivingRef> inside) {
  }

  @ConfigDescription("Creatures you strike inside your Frozen Moment field gain Apex Predator stacks every second they stay in it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stacks a struck creature gains each second in your field.", impact = "Higher values ramp the pack faster.")
    int stacksPerSecond = 1;
    @ConfigDoc(value = "Stacks big game gains each second in your field.", impact = "Higher values ramp big game faster.")
    int bigGameStacksPerSecond = 2;
    @ConfigDoc(value = "Stacks each of your hits on a creature in the field counts, instead of one.", impact = "Higher values ramp faster by hand.")
    int hitStacksInField = 2;
    @ConfigDoc(value = "How long stacks hold after a creature leaves the field or it closes, at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave longer to cash the stacks in.")
    long[] holdAfterMillisByLevel = {3_000L, 4_000L, 5_000L};
    @ConfigDoc(value = "Most stacks a player in your field gains this way.", impact = "Higher values ramp players further.")
    int playerMaxStacks = 2;
    @ConfigDoc(value = "Most struck creatures counted at once.", impact = "Higher values count bigger packs.")
    int maxTracked = 16;
    @ConfigDoc(value = "Milliseconds between two field pulses; the stack hold covers one pulse more than the hold.", impact = "Match it to Frozen Moment's pulse.")
    long pulseMillis = 1_000L;
  }
}
