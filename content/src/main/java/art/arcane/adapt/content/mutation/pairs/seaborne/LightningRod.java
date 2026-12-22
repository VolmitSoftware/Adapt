package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingPerfectGuard;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneStormStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Blocking, third ability: a hit blocked with a shield or Trident Guard calls Storm Strike's bolt on
 * whoever dealt it, wet or dry. Melee attackers are struck on the first block and then on a cadence; the shooter of a
 * blocked shot is struck within range, at most once per gap; at the top level a Perfect Guard always strikes.
 */
public final class LightningRod extends PairAbility<LightningRod.Config> {
  /** Owner, then attacker, then the blocked hits counted since the last melee strike. */
  private final Map<UUID, Map<UUID, Tally>> tallies = playerState();
  /** Owner, then struck creature, then when this ability last struck it. */
  private final Map<UUID, Map<UUID, Long>> struckAt = playerState();
  /** The hit each owner's Perfect Guard last struck for, by dispatch, so the block that follows does not strike again. */
  private final Map<UUID, Long> perfectDispatch = playerState();
  private final Subscription blocks;
  private final Subscription perfect;
  private final Subscription timed;

  public LightningRod(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("lightning_rod"));
    requires(SeaborneStormStrike.ID);
    perfect = BlockingPerfectGuard.onPerfectGuard(this::perfect);
    timed = MirrorGuard.onCancel(this::perfect);
    blocks = MirrorGuard.onBlocked(this::blocked);
  }

  @Override
  public void unregister() {
    blocks.cancel();
    perfect.cancel();
    timed.cancel();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().everyByLevel, level), 1);
    statLore(v, Format.f(byLevel(getConfig().rangeByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().shooterGapMillis, 0), 3);
    statLore(v, onOff(level >= getConfig().perfectLevel), 4);
  }

  /**
   * At the top level a Perfect Guard strikes whoever dealt the hit, outside the cadence. On a mutated Blocking line the
   * timed parry is Mirror Guard's, so its timed negate counts as one.
   */
  private void perfect(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = attacker(defender, hit);
    int level = getActiveLevel(defender);
    if (attacker == null || level < getConfig().perfectLevel || !inRange(defender, attacker, hit, level)) {
      return;
    }
    perfectDispatch.put(defender.uuid(), hit.dispatchId());
    tally(defender, attacker).count = 0;
    strike(defender, attacker, hit);
  }

  private void blocked(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = attacker(defender, hit);
    int level = getActiveLevel(defender);
    if (attacker == null || level <= 0) {
      return;
    }
    Long perfected = perfectDispatch.remove(defender.uuid());
    if (perfected != null && perfected == hit.dispatchId()) {
      return;
    }
    if (hit.damager() instanceof ProjectileRef) {
      if (inRange(defender, attacker, hit, level)) {
        strike(defender, attacker, hit);
      }
      return;
    }
    Tally tally = tally(defender, attacker);
    long now = System.currentTimeMillis();
    if (tally.count > 0 && now - tally.at > getConfig().tallyResetMillis) {
      tally.count = 0;
    }
    tally.at = now;
    boolean due = tally.count == 0 || tally.count >= byLevel(getConfig().everyByLevel, level);
    tally.count++;
    if (due && strike(defender, attacker, hit)) {
      tally.count = 1;
    }
  }

  private @Nullable LivingRef attacker(PlayerRef defender, EntityDamageByEntityEvent hit) {
    LivingRef attacker = BlockingParry.attacker(hit.damager());
    return attacker == null || attacker.uuid().equals(defender.uuid()) || Mutations.farmed(defender, attacker) ? null : attacker;
  }

  /** Melee is always in reach; a shooter must stand within the level's range. */
  private boolean inRange(PlayerRef defender, LivingRef attacker, EntityDamageByEntityEvent hit, int level) {
    if (!(hit.damager() instanceof ProjectileRef)) {
      return true;
    }
    double range = byLevel(getConfig().rangeByLevel, level);
    Loc at = defender.location();
    return attacker.location().sameWorld(at) && attacker.location().distanceSquared(at) <= range * range;
  }

  private Tally tally(PlayerRef defender, LivingRef attacker) {
    return tallies.computeIfAbsent(defender.uuid(), (UUID ignored) -> new ConcurrentHashMap<>())
        .computeIfAbsent(attacker.uuid(), (UUID ignored) -> new Tally());
  }

  private boolean strike(PlayerRef defender, LivingRef attacker, EntityDamageByEntityEvent hit) {
    return fire(defender, attacker, attacker.location(), Mutations.farmed(defender, attacker),
        new Rod(attacker, hit.damager() instanceof ProjectileRef));
  }

  @Override
  public Outcome run(BlockUse use) {
    Rod rod = context(Rod.class);
    if (rod == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    LivingRef target = rod.target();
    long now = System.currentTimeMillis();
    Map<UUID, Long> struck = struckAt.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    long playerGap = getConfig().playerGapMillis;
    long gap = target instanceof PlayerRef ? playerGap : rod.shot() ? getConfig().shooterGapMillis : 0L;
    struck.values().removeIf((Long at) -> now - at >= Math.max(playerGap, getConfig().shooterGapMillis));
    Long last = struck.get(target.uuid());
    if (gap > 0L && last != null && now - last < gap || !bolt(player, target)) {
      return Outcome.MISSED;
    }
    struck.put(target.uuid(), now);
    show(player, target, rod.shot());
    return Outcome.QUIET;
  }

  /** Storm Strike's bolt, wet or dry: the guarded pair bolt on creatures, Storm Strike's own player rules on players. */
  private static boolean bolt(PlayerRef player, LivingRef target) {
    if (target instanceof PlayerRef) {
      SeaborneStormStrike storm = SeaborneKit.storm();
      return storm != null && storm.strike(player, target, 1D, SeaborneStormStrike.Flags.NONE);
    }
    return SeaborneKit.bolt(player, target, SeaborneKit.stormDamage(player));
  }

  /** A crackle leaps from the shield to the struck creature as the bolt lands on it. */
  private void show(PlayerRef player, LivingRef target, boolean shot) {
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    cue(target.location(), new FxCue(SeaborneDeclarations.Cues.LIGHTNING_ROD, FxArgs.builder()
            .vector("from", shield.position()).number("height", target.height()).flag("shot", shot).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.ELECTRIC_SPARK, 10, 0D, target.height() * 0.5D, 0D, 0.3D, 0.05D)
            .particle(Particles.dust(SkillMaterial.BLOCKING_GLASS, 0.8F), 4, 0D, 0.1D, 0D, 0.4D, 0D)
            .particle(Particles.dust(SkillMaterial.SEABORNE_WATER, 0.8F), 4, 0D, 0.1D, 0D, 0.4D, 0D));
  }

  private static final class Tally {
    private int count;
    private long at;
  }

  private record Rod(LivingRef target, boolean shot) {
  }

  @ConfigDescription("Hits you block call Storm Strike's lightning on the attacker, and shots you block call it on the shooter.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocked melee hits between strikes on one attacker after the first, at levels 1, 2 and 3.", impact = "Lower values strike melee attackers more often.")
    int[] everyByLevel = {3, 2, 2};
    @ConfigDoc(value = "Farthest a shooter can stand and still be struck at levels 1, 2 and 3, in blocks.", impact = "Higher values reach archers farther away.")
    double[] rangeByLevel = {16D, 24D, 32D};
    @ConfigDoc(value = "Shortest time between two strikes on one shooter, in milliseconds.", impact = "Lower values strike the same archer more often.")
    long shooterGapMillis = 2_000L;
    @ConfigDoc(value = "Shortest time between two strikes on one player, in milliseconds.", impact = "Lower values strike the same player more often.")
    long playerGapMillis = 3_000L;
    @ConfigDoc(value = "Level from which a Perfect Guard always strikes.", impact = "Lower values give the sure strike earlier.")
    int perfectLevel = 3;
    @ConfigDoc(value = "How long a melee attacker's block count lasts without a new block, in milliseconds.", impact = "Higher values keep the cadence over longer pauses.")
    long tallyResetMillis = 10_000L;
  }
}
