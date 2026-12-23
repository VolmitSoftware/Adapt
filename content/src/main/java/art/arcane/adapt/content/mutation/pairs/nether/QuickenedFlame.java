package art.arcane.adapt.content.mutation.pairs.nether;

import art.arcane.adapt.api.ability.AbilityDamage;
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
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.upgraded.TimeLord;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.NetherBurn;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.NetherDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Nether leading Chronos, second ability: a hit on a burning or seared creature spends a little bottled time and
 * lands the rest of its burn at once, several times over. The fire and the sear end with the burst.
 */
public final class QuickenedFlame extends PairAbility<QuickenedFlame.Config> {
  private static final Id CLOCK = Id.minecraft("block.note_block.hat");
  private static final Id FLARE = Id.minecraft("entity.blaze.shoot");

  private final Map<UUID, Long> readyAt = new ConcurrentHashMap<>();

  public QuickenedFlame(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("fire_charge"));
    requires(TimeLord.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1) + "x", 1);
    statLore(v, Format.f(byLevel(getConfig().capByLevel, level), 0), 2);
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void unregister() {
    readyAt.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityRemoveEvent e) {
    readyAt.remove(e.entity().uuid());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || e.finalDamage() <= 0D || AbilityDamage.dealing()
        || !(NetherKit.source(e.damager()) instanceof PlayerRef player) || !(e.entity() instanceof LivingRef victim)
        || victim.uuid().equals(player.uuid()) || victim.isDead() || victim.has(EntityTrait.ARMOR_STAND)
        || !NetherBurn.burningOrSeared(victim) || getActiveLevel(player) <= 0
        || !canDamageTarget(player, victim)) {
      return;
    }
    fire(player, victim, victim.location(), Mutations.farmed(player, victim), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent hit = context(EntityDamageByEntityEvent.class);
    LivingRef victim = hit != null && hit.entity() instanceof LivingRef living ? living : null;
    PlayerRef player = use.player();
    Config config = getConfig();
    long now = System.currentTimeMillis();
    if (victim == null || readyAt.getOrDefault(victim.uuid(), 0L) > now) {
      return Outcome.MISSED;
    }
    int level = use.level();
    double cap = victim instanceof PlayerRef ? config.pvpCap : byLevel(config.capByLevel, level);
    double burst = Math.min(cap, remaining(victim, config) * byLevel(config.multiplierByLevel, level));
    if (burst < config.minBurst || !ChronoTimeBottle.spendCarried(player, config.bottleMillis / 1000D)) {
      return Outcome.MISSED;
    }
    readyAt.put(victim.uuid(), now + config.perTargetGapMillis);
    victim.setFireTicks(0);
    NetherBurn.clear(victim);
    AbilityDamage.deal(victim, burst, player);
    addStat(player, "nether.quickened-flame.damage", burst);
    cue(victim, new FxCue(NetherDeclarations.Cues.QUICKENED_FLAME, FxArgs.builder().number("damage", burst)
            .number("radius", Math.max(0.4D, victim.width() * 0.5D + 0.2D)).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback.burst(Particles.FLAME, 8, 0.4D).sound(CLOCK, 0.6F, 1.6F)
            .sound(FLARE, 0.4F, 1.4F));
    return Outcome.QUIET;
  }

  /** Damage the creature's fire and sear would still deal, one second of each counted at its own rate. */
  private static double remaining(LivingRef victim, Config config) {
    double fire = Math.max(0, victim.fireTicks()) / 20D * config.vanillaBurnDps;
    NetherBurn.Sear sear = NetherBurn.state(victim);
    double seared = sear == null ? 0D : sear.ticksLeft() / 20D * sear.dps();
    return fire + seared;
  }

  @ConfigDescription("A hit on a burning creature spends bottled time to land the rest of its burn at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Times the remaining burn lands in the burst, at levels 1, 2 and 3.", impact = "Higher values make each burst hit harder.")
    double[] multiplierByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Most damage one burst deals to a creature, at levels 1, 2 and 3.", impact = "Higher values let long burns cash in more.")
    double[] capByLevel = {16D, 20D, 24D};
    @ConfigDoc(value = "Most damage one burst deals to a player.", impact = "Higher values make the burst stronger in PvP.")
    double pvpCap = 8D;
    @ConfigDoc(value = "Bottled time one burst spends, in milliseconds.", impact = "Higher values drain the bottles faster.")
    long bottleMillis = 5000L;
    @ConfigDoc(value = "Time before the same target can be burst again, in milliseconds.", impact = "Lower values allow bursts more often on one target.")
    long perTargetGapMillis = 3000L;
    @ConfigDoc(value = "Damage per second vanilla fire deals, used to count the burn left.", impact = "Higher values make fire count for more.")
    double vanillaBurnDps = 1D;
    @ConfigDoc(value = "Least burst worth spending bottled time on.", impact = "Higher values skip bursts on nearly spent burns.")
    double minBurst = 2D;
  }
}
