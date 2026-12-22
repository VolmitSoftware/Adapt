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
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.TemperedAegis;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Blocking, third ability: whatever hits the raised shield in melee is seared and weakened for a few
 * seconds, once per attacker per gap, and Tempered Aegis repairs double from an attacker this shield seared.
 */
public final class ScorchedRim extends PairAbility<ScorchedRim.Config> {
  private static final Id WEAKNESS = Id.minecraft("weakness");

  private final Map<UUID, Map<UUID, Long>> lastSear = playerState();
  private final Subscription blocks;
  private final Subscription repairs;

  public ScorchedRim(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    blocks = MirrorGuard.onBlocked(this::blocked);
    repairs = TemperedAegis.repairMultiplier(this::repairMultiplier);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    repairs.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().searDpsByLevel, level), 1), 1);
    statLore(v, Format.duration(getConfig().searTicks * 50L, 0), 2);
    statLore(v, Format.duration(byLevel(getConfig().weaknessTicksByLevel, level) * 50L, 0), 3);
    statLore(v, "x" + Format.f(getConfig().repairMultiplier, 0), 4);
  }

  /** A melee hit the raised shield fully stopped: the attacker is seared unless this shield seared it just now. */
  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    if ((hit.cause() != DamageCause.ENTITY_ATTACK && hit.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || !(hit.damager() instanceof LivingRef attacker) || attacker.uuid().equals(defender.uuid())
        || getActiveLevel(defender) <= 0 || isProtectedFriendly(defender, attacker)
        || !TargetRules.harmable(this, defender, attacker)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    long gap = getConfig().perAttackerGapMillis / 50L;
    Map<UUID, Long> seen = lastSear.computeIfAbsent(defender.uuid(), (UUID id) -> new ConcurrentHashMap<>());
    Long last = seen.get(attacker.uuid());
    if (last != null && now - last < gap) {
      return;
    }
    if (fire(defender, attacker, attacker.location(), Mutations.farmed(defender, attacker), new Rim(attacker))) {
      seen.values().removeIf((Long at) -> now - at >= gap);
      seen.put(attacker.uuid(), now);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Rim rim = context(Rim.class);
    if (rim == null || rim.attacker().isDead() || !rim.attacker().isValid()) {
      return Outcome.MISSED;
    }
    PlayerRef defender = use.player();
    LivingRef attacker = rim.attacker();
    int level = use.level();
    if (!NetherBurn.sear(this, attacker, byLevel(getConfig().searDpsByLevel, level), getConfig().searTicks, defender)) {
      return Outcome.MISSED;
    }
    attacker.addEffect(EffectInstance.of(WEAKNESS, byLevel(getConfig().weaknessTicksByLevel, level), 0));
    Vec3 toward = attacker.location().position().subtract(defender.location().position()).withY(0D);
    Vec3 facing = toward.lengthSquared() > 1.0E-6D ? toward.normalize() : defender.location().direction().withY(0D);
    cue(defender, new FxCue(NetherDeclarations.Cues.SCORCHED_RIM, FxArgs.builder()
            .vector("toward", facing)
            .flag("main", BlockingShields.isShield(defender.inventory().mainHand()))
            .build()), FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fallback) -> fallback
        .particle(Particles.FLAME, 4, facing.x() * 0.5D, 1.15D, facing.z() * 0.5D, 0.2D, 0.02D)
        .particle(Particles.ELECTRIC_SPARK, 3, facing.x() * 0.55D, 1.2D, facing.z() * 0.55D, 0.15D, 0.05D)
        .sound(Sounds.BLOCK_FIRE_AMBIENT, 0.6F, 1.3F));
    return Outcome.QUIET;
  }

  /** Tempered Aegis's multiplier: doubled repair from an attacker this player's Scorched Rim keeps seared. */
  private double repairMultiplier(PlayerRef defender, LivingRef attacker) {
    if (attacker == null || getActiveLevel(defender) <= 0) {
      return 1D;
    }
    NetherBurn.Sear sear = NetherBurn.state(attacker);
    return sear != null && defender.uuid().equals(sear.source()) ? getConfig().repairMultiplier : 1D;
  }

  private record Rim(LivingRef attacker) {
  }

  @ConfigDescription("Melee hits your raised shield blocks sear and weaken the attacker, and Tempered Aegis repairs more from it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sear damage per second on the attacker, at levels 1, 2 and 3.", impact = "Higher values punish shield hitters harder.")
    double[] searDpsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "How long the sear lasts, in ticks; a new block restarts it rather than stacking.", impact = "Higher values burn longer.")
    int searTicks = 60;
    @ConfigDoc(value = "How long the attacker is weakened, in ticks, at levels 1, 2 and 3.", impact = "Higher values keep its hits small longer.")
    int[] weaknessTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Least time between two sears of the same attacker, in milliseconds.", impact = "Lower values refresh the sear more often.")
    long perAttackerGapMillis = 1500L;
    @ConfigDoc(value = "Tempered Aegis repair multiplier from an attacker this shield keeps seared.", impact = "Higher values keep the shield whole longer.")
    double repairMultiplier = 2D;
  }
}
