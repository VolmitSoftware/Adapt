package art.arcane.adapt.content.mutation.pairs.chronos;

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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Chronos leading Swords, third ability: an Hourglass Guard save arms a riposte at once, and that riposte also
 * carries Executioner's Edge's bonus.
 */
public final class LastSecondParry extends GuardSave<LastSecondParry.Config> {
  private static final Id CUE = Id.adapt("chronos/last_second_parry");
  private static final String HUD_KEY = "riposte";

  private final Map<UUID, Long> armedUntil = playerState();
  private final Map<UUID, Long> guardReady = playerState();

  public LastSecondParry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(getConfig().riposteBonus + getConfig().executionBonus, 0), 2);
  }

  /** Saving a life always arms a counter. Routine shield blocks have their own recovery window. */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void onShieldBlock(EntityDamageByEntityEvent hit) {
    if (!(hit.entity() instanceof PlayerRef player) || hit.cause() != DamageCause.ENTITY_ATTACK
        || !(hit.damager() instanceof LivingRef foe) || !foe.has(EntityTrait.MONSTER)
        || hit.blockedDamage() <= 0D || !ItemKinds.isSword(player.inventory().mainHand())
        || getActiveLevel(player) <= 0) {
      return;
    }
    long now = System.currentTimeMillis();
    if (guardReady.getOrDefault(player.uuid(), 0L) <= now && fire(player, foe, player.location(), false, hit)) {
      guardReady.put(player.uuid(), now + Math.max(0L, getConfig().blockRecoveryMillis));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long window = byLevel(getConfig().windowMillisByLevel, use.level());
    armedUntil.put(player.uuid(), System.currentTimeMillis() + window);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(ChronosFidelity.GLINT_LAYER).tint(ChronosFidelity.CHRONO)
          .item(player.inventory().mainHand()).forTicks((int) Math.max(1L, window / 50L)));
    }
    ChronosFidelity.hud(player, HudWidgets.CLOSING_ARC, HUD_KEY, (int) Math.max(1L, window / 50L), FxArgs.builder()
        .color(HudWidgets.COLOR, ChronosFidelity.CHRONO));
    cue(player.location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.FUNCTIONAL, player,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
        .sound(Sounds.ITEM_SHIELD_BLOCK, 0.6F, 1.6F));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || e.cause() != DamageCause.ENTITY_ATTACK) {
      return;
    }
    Long until = armedUntil.get(attacker.uuid());
    if (until == null) {
      return;
    }
    if (until < System.currentTimeMillis()) {
      armedUntil.remove(attacker.uuid(), until);
      return;
    }
    if (!ItemKinds.isSword(attacker.inventory().mainHand()) || getActiveLevel(attacker) <= 0) {
      return;
    }
    armedUntil.remove(attacker.uuid(), until);
    ChronosFidelity.hideLayer(attacker, ChronosFidelity.GLINT_LAYER);
    ChronosFidelity.endHud(attacker, HudWidgets.CLOSING_ARC, HUD_KEY);
    e.setDamage(e.damage() * (1D + getConfig().riposteBonus + getConfig().executionBonus));
    cue(e.entity().location().add(0D, 1D, 0D), FxCue.of(CUE), FxPriority.COMBAT, FxKind.AESTHETIC, attacker,
        (FxEmitter cueFx) -> cueFx
        .particle(Particles.CRIT, 12, 0D, 0D, 0D, 0.3D, 0.1D)
        .sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 0.8F));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    armedUntil.remove(e.player().uuid());
    guardReady.remove(e.player().uuid());
  }

  @ConfigDescription("An Hourglass Guard save or a shield block against a monster arms your next sword hit with Riposte and Executioner damage. Shield counters recover in eight seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds between sword counters earned by blocking a monster.", impact = "Higher values space out shield counters. Hourglass Guard always arms a counter.")
    long blockRecoveryMillis = 8_000L;
    @ConfigDoc(value = "How long the riposte stays armed after a save or block at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave more time to strike back.")
    long[] windowMillisByLevel = {2000L, 3000L, 4000L};
    @ConfigDoc(value = "Extra damage share of the riposte, as Riposte Window gives.", impact = "Higher values make the riposte hit harder.")
    double riposteBonus = 0.4D;
    @ConfigDoc(value = "Further damage share of the riposte, as Executioner's Edge gives.", impact = "Higher values make the riposte hit harder.")
    double executionBonus = 0.35D;
  }
}
