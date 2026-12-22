package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hold.Hold;
import art.arcane.adapt.api.hold.HoldEnd;
import art.arcane.adapt.api.hold.HoldImpact;
import art.arcane.adapt.api.hold.HoldPort;
import art.arcane.adapt.api.hold.HoldSpec;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerToggleSneakEvent;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.protection.ProtectionCheck;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Unarmed leading Golemancy, third ability: a sneaking empty-handed right-click lifts one of your golems, letting go of
 * sneak throws it where you look. It lands with a quake that hurts and flings everything around it, takes no fall damage
 * and goes straight back to work.
 */
public final class GolemToss extends PairAbility<GolemToss.Config> {
  private static final Id IRON_GOLEM_HURT = Id.minecraft("entity.iron_golem.hurt");
  private final Map<UUID, Long> tossed = new ConcurrentHashMap<>();
  private final Map<UUID, Carry> carried = new ConcurrentHashMap<>();

  /** A golem in a player's arms: the real hold where holds exist, else a task that keeps it above the player. */
  private record Carry(MobRef body, @Nullable Hold hold, @Nullable TaskHandle task, int level) {
  }

  public GolemToss(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("snowball"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().radiusByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().factorByLevel, level), 0), 2);
  }

  @Override
  public void unregister() {
    carried.values().forEach(this::let);
    carried.clear();
    tossed.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEntityEvent e) {
    PlayerRef player = e.player();
    if (e.hand() != Hand.MAIN_HAND || !player.isSneaking() || carried.containsKey(player.uuid())
        || !UnarmedKit.emptyHanded(player) || getActiveLevel(player) <= 0) {
      return;
    }
    Optional<GolemHandle> golem = UnarmedGolems.of(e.clicked());
    if (golem.isPresent() && player.uuid().equals(golem.get().owner())
        && allows(ProtectionCheck.INTERACT, player, e.clicked().location(), e.clicked())
        && fire(player, null, player.location(), false, golem.get())) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerToggleSneakEvent e) {
    if (!e.isSneaking()) {
      hurl(e.player());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Carry carry = carried.remove(e.player().uuid());
    if (carry != null) {
      let(carry);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL) {
      return;
    }
    Long until = tossed.get(e.entity().uuid());
    if (until == null) {
      return;
    }
    if (System.currentTimeMillis() <= until) {
      e.setCancelled(true);
    } else {
      tossed.remove(e.entity().uuid());
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    GolemHandle golem = context(GolemHandle.class);
    PlayerRef player = use.player();
    if (golem == null) {
      return Outcome.MISSED;
    }
    MobRef body = golem.entity();
    int level = use.level();
    Carry carry = lift(player, body, level);
    if (carry == null) {
      return Outcome.MISSED;
    }
    carried.put(player.uuid(), carry);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Fx.cue(this, body, new FxCue(UnarmedDeclarations.cue("golem_toss"), FxArgs.EMPTY), FxPriority.COMBAT, FxKind.AESTHETIC,
        player, (FxEmitter fx) -> fx.sound(IRON_GOLEM_HURT, 0.8F, 1.2F));
    return Outcome.INSTANT;
  }

  private @Nullable Carry lift(PlayerRef player, MobRef body, int level) {
    if (HoldPort.current().available()) {
      HoldSpec spec = HoldSpec.builder(byLevel(getConfig().maxMassByLevel, level))
          .breakFree(HoldSpec.BreakFree.NEVER)
          .maxTicks(getConfig().holdTicks)
          .onEnd((HoldEnd end) -> safe(body))
          .onImpact((HoldImpact impact) -> AdaptApi.scheduler().runAt(impact.at(), () -> land(player, body, impact.at(), level)))
          .build();
      Optional<Hold> hold = HoldPort.current().begin(player, body, spec);
      return hold.map((Hold held) -> new Carry(body, held, null, level)).orElse(null);
    }
    int[] left = {getConfig().holdTicks};
    TaskHandle[] task = new TaskHandle[1];
    Runnable stop = () -> {
      if (task[0] != null) {
        task[0].cancel();
      }
    };
    task[0] = AdaptApi.scheduler().repeatEntity(body, () -> {
      if (--left[0] < 0 || !player.isValid() || !body.isValid() || body.isDead()) {
        stop.run();
        carried.remove(player.uuid());
        return;
      }
      body.teleportKeepingRotation(player.location().add(0D, player.height() + getConfig().carryLift, 0D), TeleportCause.PLUGIN);
      body.setFallDistance(0F);
    }, 1L, 1L, stop);
    safe(body);
    return new Carry(body, null, task[0], level);
  }

  private void hurl(PlayerRef player) {
    Carry carry = carried.remove(player.uuid());
    if (carry == null) {
      return;
    }
    Vec3 velocity = player.location().direction().normalize().multiply(getConfig().force).withY(getConfig().upward);
    if (carry.hold() != null) {
      if (carry.hold().active()) {
        carry.hold().release(velocity);
      }
      return;
    }
    if (carry.task() != null) {
      carry.task().cancel();
    }
    MobRef body = carry.body();
    body.setVelocity(velocity);
    safe(body);
    Flight.follow(body, getConfig().maxFlightTicks, (Flight flight) -> {
      if (flight.landed() || flight.wall() != null) {
        land(player, body, body.location(), carry.level());
        return true;
      }
      return false;
    });
  }

  private void let(Carry carry) {
    if (carry.hold() != null && carry.hold().active()) {
      carry.hold().drop();
    }
    if (carry.task() != null) {
      carry.task().cancel();
    }
  }

  private void safe(MobRef body) {
    tossed.put(body.uuid(), System.currentTimeMillis() + getConfig().safeMillis);
  }

  private void land(PlayerRef player, MobRef body, Loc at, int level) {
    safe(body);
    body.setFallDistance(0F);
    double radius = byLevel(getConfig().radiusByLevel, level);
    double attack = body.hasAttribute(Attributes.ATTACK_DAMAGE) ? body.attributeValue(Attributes.ATTACK_DAMAGE)
        : getConfig().fallbackAttack;
    double damage = attack * byLevel(getConfig().factorByLevel, level);
    for (LivingRef creature : UnarmedKit.foes(this, player, at, radius, UnarmedKit.MAX_CREATURES)) {
      if (creature.uuid().equals(body.uuid()) || UnarmedGolems.of(creature).isPresent()) {
        continue;
      }
      AbilityDamage.deal(creature, damage, player);
      if (!(creature instanceof PlayerRef)) {
        creature.setVelocity(new Vec3(0D, getConfig().lift, 0D));
      }
    }
    Fx.cue(this, at, new FxCue(UnarmedDeclarations.cue("golem_quake"), FxArgs.builder().number("radius", radius).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .particle(Particles.EXPLOSION, 1, 0D, 0D, 0D, 0D, 0D)
            .sound(Sounds.ENTITY_GENERIC_EXPLODE, 0.5F, 0.8F));
  }

  @ConfigDescription("Sneak and right-click your own golem with empty hands to lift it, stop sneaking to throw it; it lands with a quake.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks around the landing the quake reaches at levels 1, 2 and 3.", impact = "Higher values hit a wider circle.")
    double[] radiusByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Share of the golem's attack the quake deals at levels 1, 2 and 3.", impact = "Higher values hit harder.")
    double[] factorByLevel = {1D, 1.25D, 1.5D};
    @ConfigDoc(value = "Heaviest golem the lift can hold at levels 1, 2 and 3, where real holds exist; an iron golem weighs about 465.", impact = "Higher values let you lift heavier golems.")
    double[] maxMassByLevel = {520D, 640D, 760D};
    @ConfigDoc(value = "Upward speed the quake gives creatures it hits, players excepted.", impact = "Higher values fling them higher.")
    double lift = 0.6D;
    @ConfigDoc(value = "Throw force.", impact = "Higher values throw the golem farther.")
    double force = 1.4D;
    @ConfigDoc(value = "Upward part of the throw.", impact = "Higher values arc the golem higher.")
    double upward = 0.4D;
    @ConfigDoc(value = "Ticks the golem can be held before it is dropped.", impact = "Higher values allow longer carries.")
    int holdTicks = 100;
    @ConfigDoc(value = "Blocks above your head the golem rides, where real holds do not exist.", impact = "Higher values lift it higher.")
    double carryLift = 0.3D;
    @ConfigDoc(value = "Time the golem takes no fall damage after a lift or throw, in milliseconds.", impact = "Higher values cover longer flights.")
    long safeMillis = 6000L;
    @ConfigDoc(value = "Longest the throw is followed, in ticks, where real holds do not exist.", impact = "Higher values follow longer throws.")
    int maxFlightTicks = 40;
    @ConfigDoc(value = "Attack used when the golem's attack cannot be read.", impact = "Match it to an iron golem's attack.")
    double fallbackAttack = 15D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
