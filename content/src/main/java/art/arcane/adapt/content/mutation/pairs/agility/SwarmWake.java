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
import art.arcane.adapt.content.mutation.pairs.SummonedBees;
import art.arcane.adapt.content.mutation.pairs.herbalism.HerbalismParts;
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
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.world.BlockRef;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agility leading Herbalism, third ability: while you run near top speed, a creature you hit or that hits you is chased
 * by a few bees from the nearest plant or the wild ones around you. They sting it for a few seconds and fly off. Mobs
 * only; each creature calls a swarm once in a while.
 */
public final class SwarmWake extends PairAbility<SwarmWake.Config> {
  private static final Id CUE = Id.adapt("agility/swarm_wake");
  private static final int PRUNE_AT = 256;
  private final Map<UUID, Long> calledAt = new ConcurrentHashMap<>();

  public SwarmWake(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("beehive"));
    requires(Slipstream.ID);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().beesByLevel, level), 0), 1);
    statLore(v, Format.duration(getConfig().swarmTicks * 50L, 0), 2);
    statLore(v, Format.pc(getConfig().runShare, 0), 3);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing()) {
      return;
    }
    PlayerRef runner;
    LivingRef target;
    if (e.entity() instanceof PlayerRef struck) {
      runner = struck;
      target = attacker(e.damager());
    } else if (attacker(e.damager()) instanceof PlayerRef striker && e.entity() instanceof LivingRef hit) {
      runner = striker;
      target = hit;
    } else {
      return;
    }
    if (target == null || target instanceof PlayerRef || target.isDead() || SummonedBees.isSummoned(target)
        || !runner.isSprinting() || getActiveLevel(runner) <= 0
        || AgilityMoves.runProgress(runner) < getConfig().runShare || !due(target)) {
      return;
    }
    fire(runner, target, target.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!(use.target() instanceof LivingRef target) || !due(target) || !canDamageTarget(player, target)) {
      return Outcome.MISSED;
    }
    BlockRef plant = HerbalismParts.plantNear(player.location(), getConfig().plantReach, player);
    int life = getConfig().swarmTicks;
    List<MobRef> bees = SummonedBees.muster(player, plant, getConfig().wildReach,
        byLevel(getConfig().beesByLevel, use.level()), life);
    if (bees.isEmpty()) {
      return Outcome.MISSED;
    }
    calledAt.put(target.uuid(), AdaptApi.clock().millis());
    prune();
    SummonedBees.sic(bees, target, getConfig().stingsPerBee);
    addStat(player, "agility.swarm-wake.bees", bees.size());
    Loc from = plant == null ? bees.getFirst().location() : plant.center();
    draw(player, from, target, bees.size());
    return Outcome.QUIET;
  }

  /** A pollen stream from the plant to the target and a rising buzz; plain viewers get the stream in dust. */
  private void draw(PlayerRef player, Loc from, LivingRef target, int bees) {
    Loc to = target.location().add(0D, target.height() * 0.6D, 0D);
    Vec3 span = to.position().subtract(from.position());
    cue(from, new FxCue(CUE, AgilityMoves.args(this).number("dx", span.x()).number("dy", span.y())
        .number("dz", span.z()).number("bees", bees).color("pollen", SkillMaterial.HERBALISM_POLLEN).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
            .line(Particles.dust(SkillMaterial.HERBALISM_POLLEN, 0.6F), to.x(), to.y(), to.z(), getConfig().plainMotes)
            .sound(Sounds.ENTITY_BEE_POLLINATE, 0.9F, 1.2F));
  }

  private boolean due(LivingRef target) {
    Long at = calledAt.get(target.uuid());
    return at == null || AdaptApi.clock().millis() - at >= getConfig().perTargetMillis;
  }

  private void prune() {
    if (calledAt.size() < PRUNE_AT) {
      return;
    }
    long now = AdaptApi.clock().millis();
    calledAt.values().removeIf((Long at) -> now - at >= getConfig().perTargetMillis);
  }

  private static @Nullable LivingRef attacker(EntityRef damager) {
    if (damager instanceof ProjectileRef projectile && projectile.shooter() instanceof LivingRef shooter) {
      return shooter;
    }
    return damager instanceof LivingRef living ? living : null;
  }

  @ConfigDescription("While running near top speed, creatures you hit or that hit you are chased by a few bees.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bees that answer at levels 1, 2 and 3.", impact = "Higher values send a bigger swarm.")
    int[] beesByLevel = {2, 3, 4};
    @ConfigDoc(value = "Ticks the bees chase the target before they fly off.", impact = "Higher values keep them stinging longer.")
    int swarmTicks = 160;
    @ConfigDoc(value = "Stings each bee lands before it calms down.", impact = "Higher values poison and hurt the target more.")
    int stingsPerBee = 2;
    @ConfigDoc(value = "Milliseconds before the same creature can call another swarm.", impact = "Lower values let one target draw more bees.")
    long perTargetMillis = 10_000L;
    @ConfigDoc(value = "Share of Slipstream's top speed you must be running at, from 0 to 1.", impact = "Lower values call bees at slower runs.")
    double runShare = 0.6D;
    @ConfigDoc(value = "How far from you a plant can raise bees, in blocks.", impact = "Higher values find plants in sparser ground.")
    double plantReach = 4D;
    @ConfigDoc(value = "How far from you wild bees answer, in blocks.", impact = "Higher values call wild bees from further off.")
    double wildReach = 12D;
    @ConfigDoc(value = "Pollen motes in the plain-view stream.", impact = "Higher values draw a denser stream.")
    int plainMotes = 6;
  }
}
