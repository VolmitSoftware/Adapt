package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.declare.Declarations;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressurePoint;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.UnbrokenCombo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Unarmed, first ability: with your off hand empty, every few sword hits while Blade Flow runs add a
 * free punch that presses the target as Pressure Point does and starts your Combo Chain.
 */
public final class PommelStrike extends PairAbility<PommelStrike.Config> {
  private final Map<UUID, Integer> hits = new ConcurrentHashMap<>();

  public PommelStrike(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_nugget"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().everyHitsByLevel, level), 1);
    statLore(v, Format.pc(byLevel(getConfig().punchShareByLevel, level), 0), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    ItemRef off = player.inventory().offHand();
    if ((off != null && !off.isEmpty()) || SwordsKit.flowStacks(player) <= 0) {
      hits.remove(player.uuid());
      return;
    }
    int count = hits.merge(player.uuid(), 1, Integer::sum);
    if (count < byLevel(getConfig().everyHitsByLevel, combat.level())) {
      return;
    }
    hits.remove(player.uuid());
    fire(player, combat.target(), combat.target().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    hits.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    if (e == null || target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    e.setDamage(e.damage() + (getConfig().fistDamage * byLevel(getConfig().punchShareByLevel, use.level())));
    if (Declarations.registered()) {
      use.player().swingHand(Hand.OFF_HAND);
    }
    int slow = UnarmedPressure.stack(target, UnarmedPressure.SLOWNESS, getConfig().maxSlownessAmplifier,
        getConfig().slownessTicks);
    UnarmedPressurePoint.strikeFx(this, player, target, slow, false);
    cue(target.location().add(0, target.height() * 0.6D, 0), new FxCue(SwordsPairCues.POMMEL_STRIKE, FxArgs.builder().vector("direction", player.location().direction()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> {
        });
    player.swingHand(Hand.OFF_HAND);
    UnbrokenCombo combo = combo(player);
    if (combo != null) {
      AdaptApi.scheduler().runEntity(player, () -> startCombo(player, target, combo), 1L);
    }
    return Outcome.INSTANT;
  }

  /** Builds one Combo Chain stack the tick after the sword hit, once Unbroken Combo has let go of the sword's hit. */
  private void startCombo(PlayerRef player, LivingRef target, UnbrokenCombo combo) {
    if (!player.isOnline() || combo.getActiveLevel(player) <= 0) {
      return;
    }
    int level = combo.getActiveLevel(player);
    int max = combo.getMaxStacks(level);
    int stacks = combo.combo.build(player, max, combo.getComboWindowMillis(level), System.currentTimeMillis());
    UnarmedComboChain.feedback(this, player, target.location(), stacks, max);
  }

  private static @Nullable UnbrokenCombo combo(PlayerRef player) {
    UnbrokenCombo combo = PairAbility.owned(UnbrokenCombo.ID, UnbrokenCombo.class);
    return combo == null || !combo.isEnabled() || combo.getActiveLevel(player) <= 0 ? null : combo;
  }

  @ConfigDescription("Every few sword hits in Blade Flow add a free off hand punch that presses the target and starts a combo.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sword hits in Blade Flow per free punch, at levels 1, 2 and 3.", impact = "Lower values punch more often.")
    int[] everyHitsByLevel = {3, 3, 2};
    @ConfigDoc(value = "Share of a fist's damage the free punch adds, at levels 1, 2 and 3.", impact = "Higher values make the punch hit harder.")
    double[] punchShareByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Damage of a full fist punch.", impact = "Higher values make every free punch hit harder.")
    double fistDamage = 2D;
    @ConfigDoc(value = "Highest Slowness amplifier the punch's pressure builds to; 0 is Slowness I.", impact = "Higher values let repeated punches slow harder.")
    int maxSlownessAmplifier = 1;
    @ConfigDoc(value = "Ticks the pressure's Slowness lasts.", impact = "Higher values keep the target slowed longer.")
    int slownessTicks = 40;
  }
}
