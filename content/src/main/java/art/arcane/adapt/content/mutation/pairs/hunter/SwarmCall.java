package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.Wildgrowth;
import art.arcane.adapt.content.adaptation.hunter.HunterFidelity;
import art.arcane.adapt.content.mutation.pairs.BeeFlight;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismParts;
import art.arcane.adapt.platform.TaskHandle;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Hunter leading Herbalism, first ability: a hit that gets through to you while a plant stands within reach conjures a
 * swarm out of that plant. The bees sting the attacker for a few seconds under a per-second budget and a damage cap per
 * swarm. They are conjured, never wild, and die to any hit.
 */
public final class SwarmCall extends PairAbility<SwarmCall.Config> {
  private static final Id POISON = Id.minecraft("poison");
  private static final Id BEE_LOOP = Id.minecraft("entity.bee.loop_aggressive");
  private static final int TICK_PERIOD = 2;
  private static final int TICKS_PER_SECOND = 20;
  private static final int REFLY_TICKS = 10;
  private final Map<UUID, Swarm> swarms = playerState();

  public SwarmCall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bee_nest"));
    requires(Wildgrowth.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().beesByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().damageCapByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || swarms.containsKey(player.uuid())) {
      return;
    }
    LivingRef attacker = attacker(e.damager());
    if (attacker != null && !attacker.uuid().equals(player.uuid()) && !SummonedBees.isSummoned(attacker)) {
      fire(player, attacker, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || swarms.containsKey(player.uuid())
        || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    BlockRef plant = HerbalismParts.plantNear(player.location(), getConfig().plantReach, player);
    if (plant == null) {
      return Outcome.MISSED;
    }
    int level = use.level();
    List<MobRef> bees = SummonedBees.muster(player, plant, 0D, byLevel(getConfig().beesByLevel, level),
        getConfig().swarmTicks);
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    for (MobRef bee : bees) {
      bee.setInvulnerable(false);
      bee.setAttributeBase(Attributes.MAX_HEALTH, getConfig().beeHealth);
      bee.setHealth(getConfig().beeHealth);
    }
    Swarm swarm = new Swarm(attacker, bees, attacker instanceof PlayerRef ? getConfig().playerDamageCap
        : byLevel(getConfig().damageCapByLevel, level), attacker instanceof PlayerRef);
    swarms.put(player.uuid(), swarm);
    fly(swarm, true);
    AtomicReference<TaskHandle> task = new AtomicReference<>();
    task.set(AdaptApi.scheduler().repeatEntity(attacker, () -> tick(player, swarm, task), TICK_PERIOD, TICK_PERIOD,
        () -> swarms.remove(player.uuid(), swarm)));
    cue(plant.center(), new FxCue(HunterFidelity.CUE_SWARM_CALL, FxArgs.builder()
            .vector("to", attacker.location().add(0D, attacker.height() * 0.5D, 0D).position())
            .integer("bees", bees.size()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> emitter
            .particle(Particles.SPORE_BLOSSOM_AIR, 8, 0D, 0.5D, 0D, 0.4D, 0.02D)
            .dustBurst(SkillMaterial.HERBALISM_POLLEN, 6, 0.4D, 0.8F)
            .sound(BEE_LOOP, 0.7F, 1.1F));
    HudStatus.cooldown(player, this, cooldownMillis(level));
    addStat(player, "hunter.swarm-call.swarms", 1);
    return Outcome.QUIET;
  }

  private void tick(PlayerRef player, Swarm swarm, AtomicReference<TaskHandle> task) {
    swarm.age += TICK_PERIOD;
    LivingRef target = swarm.target;
    swarm.bees.removeIf((MobRef bee) -> !bee.isValid() || bee.isDead());
    if (swarm.age > getConfig().swarmTicks || swarm.bees.isEmpty() || !player.isOnline() || !target.isValid()
        || target.isDead()) {
      end(player, swarm, task);
      return;
    }
    if (swarm.age % REFLY_TICKS == 0) {
      fly(swarm, false);
    }
    double remaining = swarm.cap - swarm.dealt;
    int perSecond = swarm.againstPlayer ? getConfig().playerStingsPerSecond : getConfig().stingsPerSecond;
    swarm.stingAges.removeIf((Integer age) -> age <= swarm.age - TICKS_PER_SECOND);
    if (remaining <= 0D || swarm.stingAges.size() >= perSecond || !canDamageTarget(player, target)) {
      return;
    }
    MobRef bee = stinger(swarm);
    if (bee == null) {
      return;
    }
    double damage = Math.min(remaining, swarm.againstPlayer ? getConfig().playerDamage : getConfig().stingDamage);
    swarm.dealt += damage;
    swarm.stingAges.add(swarm.age);
    AbilityDamage.deal(target, damage, player);
    if (!swarm.againstPlayer) {
      target.addEffect(EffectInstance.of(POISON, getConfig().poisonTicks, getConfig().poisonAmplifier));
    }
    fx(bee.location(), FxPriority.COMBAT, FxKind.AESTHETIC, player).sound(Sounds.ENTITY_BEE_STING, 0.8F, 1F);
    addStat(player, "hunter.swarm-call.stings", 1);
  }

  /** The next living bee within reach of the target, rotating through the swarm. */
  private @Nullable MobRef stinger(Swarm swarm) {
    double reach = getConfig().stingReach;
    Loc at = swarm.target.location();
    int size = swarm.bees.size();
    for (int i = 0; i < size; i++) {
      MobRef bee = swarm.bees.get((swarm.next + i) % size);
      if (bee.location().sameWorld(at) && bee.location().distanceSquared(at) <= reach * reach) {
        swarm.next = (swarm.next + i + 1) % size;
        return bee;
      }
    }
    return null;
  }

  private void fly(Swarm swarm, boolean all) {
    double reach = getConfig().stingReach;
    Loc at = swarm.target.location();
    for (MobRef bee : swarm.bees) {
      if (all || !bee.location().sameWorld(at) || bee.location().distanceSquared(at) > reach * reach) {
        AdaptApi.scheduler().runEntity(bee, () -> BeeFlight.fly(bee,
            () -> swarm.target.location().add(0D, swarm.target.height() * 0.5D, 0D), getConfig().flightSpeed,
            reach * 0.8D, all ? getConfig().swarmTicks : REFLY_TICKS));
      }
    }
  }

  private void end(PlayerRef player, Swarm swarm, AtomicReference<TaskHandle> task) {
    swarms.remove(player.uuid(), swarm);
    TaskHandle handle = task.get();
    if (handle != null) {
      handle.cancel();
    }
  }

  private static @Nullable LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  /** One running swarm: who it stings, its bees, the damage it has dealt and when each sting of the last second landed. */
  private static final class Swarm {
    private final LivingRef target;
    private final List<MobRef> bees;
    private final double cap;
    private final boolean againstPlayer;
    private final Deque<Integer> stingAges = new ArrayDeque<>();
    private double dealt;
    private int age;
    private int next;

    private Swarm(LivingRef target, List<MobRef> bees, double cap, boolean againstPlayer) {
      this.target = target;
      this.bees = new CopyOnWriteArrayList<>(bees);
      this.cap = cap;
      this.againstPlayer = againstPlayer;
    }
  }

  @ConfigDescription("A hit that gets through to you near plants conjures bees out of them that sting the attacker for a few seconds, under a damage cap.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bees conjured at levels 1, 2 and 3.", impact = "Higher values conjure a bigger swarm.")
    int[] beesByLevel = {3, 5, 8};
    @ConfigDoc(value = "Most damage one swarm deals to a creature at levels 1, 2 and 3.", impact = "Higher values let a swarm deal more before it stops stinging.")
    double[] damageCapByLevel = {24D, 30D, 36D};
    @ConfigDoc(value = "How far from you a plant can be for the bees to rise from it, in blocks.", impact = "Higher values let bees rise from plants farther away.")
    double plantReach = 8D;
    @ConfigDoc(value = "Ticks the swarm lasts before the bees vanish.", impact = "Higher values keep the swarm stinging longer.")
    int swarmTicks = 120;
    @ConfigDoc(value = "Stings the whole swarm lands per second on a creature.", impact = "Higher values sting faster.")
    int stingsPerSecond = 3;
    @ConfigDoc(value = "Damage of one sting on a creature.", impact = "Higher values make each sting hurt more.")
    double stingDamage = 2D;
    @ConfigDoc(value = "Ticks of poison one sting gives a creature.", impact = "Higher values poison longer.")
    int poisonTicks = 80;
    @ConfigDoc(value = "Poison level a sting gives a creature, 0 being level I.", impact = "Higher values poison harder.")
    int poisonAmplifier = 0;
    @ConfigDoc(value = "Stings the whole swarm lands per second on a player.", impact = "Higher values sting players faster.")
    int playerStingsPerSecond = 1;
    @ConfigDoc(value = "Damage of one sting on a player.", impact = "Higher values make stings on players hurt more.")
    double playerDamage = 1D;
    @ConfigDoc(value = "Most damage one swarm deals to a player.", impact = "Higher values let a swarm hurt a player more.")
    double playerDamageCap = 6D;
    @ConfigDoc(value = "Health of a conjured bee; any hit kills it.", impact = "Higher values make the bees harder to swat.")
    double beeHealth = 2D;
    @ConfigDoc(value = "Blocks from the attacker a bee must be within to sting.", impact = "Higher values let distant bees sting.")
    double stingReach = 3D;
    @ConfigDoc(value = "Speed the bees fly at.", impact = "Higher values fly faster.")
    double flightSpeed = 1.4D;

    public Config() {
      cooldownMillisByLevel = new long[]{15_000L, 12_000L, 10_000L};
    }
  }
}
