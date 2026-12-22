package art.arcane.adapt.content.mutation.pairs.nether;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemRegistry;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerJoinEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Golemancy, second ability: your golems throw wither skulls. Every golem you own that is fighting
 * something in range, up to a few at a time, throws a Wither King skull on its own timer. The blast hurts the target and
 * the hostile creatures beside it, nobody else.
 */
public final class SkullBattery extends PairAbility<SkullBattery.Config> {
  private final Map<UUID, Map<UUID, Long>> readyAt = playerState();
  private final GolemOwnerTicks ticks;

  /** One golem's throw at the target it fights. */
  private record Throw(MobRef golem, LivingRef target) {
  }

  public SkullBattery(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("skeleton_skull"));
    ticks = new GolemOwnerTicks(() -> getConfig().checkTicks, this::tick);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().throwersByLevel, level), 1);
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 0), 2);
    statLore(v, Format.f(getConfig().directDamage, 0), 3);
    statLore(v, Format.f(getConfig().range, 0), 4);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void onLevelChanged(PlayerRef player, int level) {
    if (level > 0) {
      ticks.start(player);
    } else {
      ticks.stop(player);
    }
  }

  @Override
  public void unregister() {
    ticks.stopAll();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerJoinEvent e) {
    if (getActiveLevel(e.player()) > 0) {
      ticks.start(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    ticks.stop(e.player());
  }

  private void tick(PlayerRef owner, long run) {
    int level = getActiveLevel(owner);
    if (level <= 0 || !owner.isOnline()) {
      ticks.stop(owner);
      return;
    }
    Optional<GolemRegistry> registry = GolemancyRuntime.registry();
    if (registry.isEmpty()) {
      return;
    }
    List<Throw> fighting = new ArrayList<>();
    for (GolemHandle handle : registry.get().loadedOf(owner.uuid())) {
      MobRef golem = handle.entity();
      if (handle.isRetired() || golem == null || !golem.isValid() || golem.isDead()) {
        continue;
      }
      LivingRef target = golem.target();
      if (target != null && fightable(owner, golem, target)) {
        fighting.add(new Throw(golem, target));
      }
    }
    fighting.sort(Comparator.comparing((Throw t) -> t.golem().uuid()));
    Map<UUID, Long> timers = readyAt.computeIfAbsent(owner.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    long now = AdaptApi.clock().tick();
    int throwers = byLevel(getConfig().throwersByLevel, level);
    for (int i = 0; i < fighting.size() && i < throwers; i++) {
      Throw shot = fighting.get(i);
      if (now >= timers.getOrDefault(shot.golem().uuid(), 0L)
          && fire(owner, shot.target(), shot.golem().location(), false, shot)) {
        timers.put(shot.golem().uuid(), now + byLevel(getConfig().intervalMillisByLevel, level) / 50L);
      }
    }
  }

  private boolean fightable(PlayerRef owner, MobRef golem, LivingRef target) {
    return target.isValid() && !target.isDead() && !target.uuid().equals(owner.uuid())
        && NetherKit.within(golem, target, getConfig().range)
        && (target instanceof PlayerRef || !TargetRules.claimed(target)) && TargetRules.harmable(this, owner, target);
  }

  @Override
  public Outcome run(BlockUse use) {
    Throw shot = context(Throw.class);
    if (shot == null) {
      return Outcome.MISSED;
    }
    PlayerRef owner = use.player();
    Config c = getConfig();
    MobRef golem = shot.golem();
    Loc hand = golem.location().add(0D, golem.height() * c.handHeight, 0D);
    Vec3 aim = shot.target().location().add(0D, shot.target().height() * 0.6D, 0D).position()
        .subtract(hand.position()).normalize();
    UUID struck = shot.target().uuid();
    EntityRef skull = NetherKit.conjureSkull(this, owner, hand.add(aim.multiply(c.muzzle)), aim,
        new NetherKit.SkullShot(c.directDamage, c.blastRadius, c.witherAmplifier, c.witherTicks,
            (LivingRef victim) -> inBlast(victim, struck)), null);
    if (skull == null) {
      return Outcome.MISSED;
    }
    cue(hand, new FxCue(NetherDeclarations.Cues.SKULL_BATTERY, FxArgs.builder().vector("to", aim.multiply(2D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner, (FxEmitter fallback) -> fallback
            .burst(Particles.SMOKE, 6, 0.25D)
            .sound(Id.minecraft("entity.wither.shoot"), 0.5F, 1.4F));
    return Outcome.QUIET;
  }

  /** The blast hurts the creature the golem fights and the hostile creatures near it, never anything claimed. */
  static boolean inBlast(LivingRef victim, UUID struck) {
    return victim.uuid().equals(struck) || (victim.has(EntityTrait.ENEMY) && !TargetRules.claimed(victim));
  }

  @ConfigDescription("Some of your golems throw wither skulls at what they fight.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many golems throw at once, at levels 1, 2 and 3.", impact = "Higher values field more artillery.")
    int[] throwersByLevel = {2, 3, 4};
    @ConfigDoc(value = "Milliseconds between one golem's throws, at levels 1, 2 and 3.", impact = "Lower values throw more often.")
    long[] intervalMillisByLevel = {8000L, 6000L, 5000L};
    @ConfigDoc(value = "Blocks within which a golem's target draws a skull.", impact = "Higher values reach further.")
    double range = 16D;
    @ConfigDoc(value = "Damage the skull deals to the creature it strikes.", impact = "Higher values hit harder.")
    double directDamage = 8D;
    @ConfigDoc(value = "Radius of the skull blast in blocks.", impact = "Higher values catch more creatures.")
    double blastRadius = 2D;
    @ConfigDoc(value = "Wither level a struck creature gets, 0 for I.", impact = "Higher values wither faster.")
    int witherAmplifier = 1;
    @ConfigDoc(value = "Ticks the Wither lasts.", impact = "Higher values wither for longer.")
    int witherTicks = 100;
    @ConfigDoc(value = "Ticks between looks at your golems for targets.", impact = "Lower values react sooner but cost more.")
    int checkTicks = 10;
    @ConfigDoc(value = "How high on a golem the skull leaves, as a share of its height.", impact = "Higher values launch from higher.")
    double handHeight = 0.8D;
    @ConfigDoc(value = "How far in front of the golem the skull appears, in blocks.", impact = "Higher values clear the golem's body.")
    double muzzle = 1.2D;
  }
}
