package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.motion.MotionPort;
import art.arcane.adapt.api.motion.MotionTuning;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.agility.AgilityRoll;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.motion.MotionLedger;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

import java.util.Map;

/**
 * Discovery leading Agility, third ability: a fall that would drop you to Experimental Resistance's threshold rolls
 * you out of it as a Roll Landing would, no sneak needed, paid in levels instead of food.
 */
public final class CalculatedFall extends PairAbility<CalculatedFall.Config> {
  private static final Rgb FALL_WHITE = new Rgb(236, 240, 248);
  private final AgilityRoll roll = new AgilityRoll(this, playerState());

  public CalculatedFall(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("hay_block"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, levelCost(level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)
        || getActiveLevel(player) <= 0 || player.health() - e.finalDamage() > getConfig().healthThreshold) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null || e.damage() <= 0D || !ResistCost.spendLevels(player, levelCost(use.level()))) {
      return Outcome.MISSED;
    }
    MotionPort motion = MotionLedger.port();
    if (motion.available()) {
      e.setCancelled(true);
      motion.grant(player, DiscoveryDeclarations.KERNEL_CALCULATED_FALL, new MotionTuning(use.level(), Map.of(
          "minFallSpeed", getConfig().predictFallSpeed)));
      motion.charge(player, DiscoveryDeclarations.KERNEL_CALCULATED_FALL, 1, (int) (cooldownMillis(use.level()) / 50L));
      cue(player.location(), new FxCue(DiscoveryDeclarations.CUE_XP_SHIELD, FxArgs.builder().integer("levels", levelCost(use.level())).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter ring) -> TradeLooks.pingRig(this, player.location(), 0.3D,
              1.2D, 10, FALL_WHITE, FxKind.AESTHETIC, player));
      return Outcome.INSTANT;
    }
    double absorbed = e.damage() * Math.max(0D, Math.min(1D, getConfig().reduction));
    e.setDamage(Math.max(0D, e.damage() - absorbed));
    if (e.damage() <= 0.01D) {
      e.setCancelled(true);
    }
    roll.roll(player, getConfig().proneTicks, absorbed);
    TradeLooks.ping(this, player.location(), 0.3D, 1.2D, 10, FALL_WHITE, FxKind.AESTHETIC, player);
    return Outcome.INSTANT;
  }

  int levelCost(int level) {
    return Math.max(0, byLevel(getConfig().levelCostByLevel, level));
  }

  @ConfigDescription("A fall deep enough to set off Experimental Resistance rolls you out of it, paid in levels.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health a fall must leave you at or below to set the roll off, as Experimental Resistance's threshold.", impact = "Higher values roll you out of milder falls.")
    double healthThreshold = 10D;
    @ConfigDoc(value = "Levels a roll costs at levels 1, 2 and 3.", impact = "Lower values make the roll cheaper.")
    int[] levelCostByLevel = {3, 2, 1};
    @ConfigDoc(value = "Share of the fall the roll takes away.", impact = "Higher values soften the fall more.")
    double reduction = 0.5D;
    @ConfigDoc(value = "Ticks you stay low after the roll.", impact = "Higher values keep the roll pose longer.")
    int proneTicks = 10;
    @ConfigDoc(value = "Falling speed, in blocks per tick, past which a client with the mod softens the landing before the server confirms it.", impact = "Lower values predict the roll on shorter falls.")
    double predictFallSpeed = 0.9D;

    public Config() {
      cooldownMillisByLevel = new long[]{60_000L, 45_000L, 30_000L};
    }
  }
}
