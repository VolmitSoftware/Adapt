package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.BlockingParry;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Axes leading Blocking, third ability: a melee hit met by a shield raised a moment before, with an axe in the main
 * hand, gives the attacker your full Sundering Cleave shred at once. Mobs reel under Slowness and Weakness; a player's
 * main-hand item goes on a short cooldown instead.
 */
public final class SplinterGuard extends PairAbility<SplinterGuard.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id WEAKNESS = Id.minecraft("weakness");
  private final BlockingParry raised = new BlockingParry(this, playerState());
  private final Map<UUID, Long> pending = playerState();
  private final Map<UUID, Map<UUID, Long>> caught = playerState();

  public SplinterGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_trapdoor"));
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(reelTicks(level) * 50L, 1), 1);
  }

  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void raise(PlayerInteractEvent e) {
    raised.raise(e);
  }

  /**
   * A melee hit inside the timing window, facing it, with an axe and a shield in hand. A shield raised too recently to
   * block yet takes the hit as a vanilla block would, unless Mirror Guard is there to answer it.
   */
  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void timed(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender) || AbilityDamage.dealing()
        || (e.cause() != DamageCause.ENTITY_ATTACK && e.cause() != DamageCause.ENTITY_SWEEP_ATTACK)
        || !(e.damager() instanceof LivingRef attacker) || attacker.uuid().equals(defender.uuid())
        || getActiveLevel(defender) <= 0 || !BlockingShields.isShield(defender.inventory().offHand())
        || !AxesKit.countsAsAxe(defender, defender.inventory().mainHand())) {
      return;
    }
    long mirror = mirrorWindow(defender);
    long now = System.currentTimeMillis();
    if (!raised.timed(defender, Math.max(getConfig().windowMillis, mirror), now)
        || !BlockingParry.faces(defender, attacker, getConfig().minFacingAlignment)) {
      return;
    }
    pending.put(defender.uuid(), e.dispatchId());
    if (BlockingShields.blocker(this, e) == null && mirror <= 0L) {
      e.setCancelled(true);
    }
  }

  /** The timed hit was stopped, by the shield or a guard: the attacker splinters. */
  @ReceiveCancelledEvents
  @Handle(priority = EventPriority.MONITOR)
  public void stopped(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef defender) || !(e.damager() instanceof LivingRef attacker)
        || !pending.remove(defender.uuid(), e.dispatchId())) {
      return;
    }
    if (!e.isCancelled() && BlockingShields.blocker(this, e) == null) {
      return;
    }
    raised.consume(defender);
    fire(defender, attacker, attacker.location(), Mutations.farmed(defender, attacker), new Catch(attacker));
  }

  @Override
  public Outcome run(BlockUse use) {
    Catch hit = context(Catch.class);
    PlayerRef player = use.player();
    if (hit == null || !TargetRules.harmable(this, player, hit.attacker()) || !ready(player, hit.attacker())) {
      return Outcome.MISSED;
    }
    LivingRef attacker = hit.attacker();
    int level = use.level();
    shred(player, attacker);
    int reel = reelTicks(level);
    if (attacker instanceof PlayerRef target) {
      ItemRef weapon = target.inventory().mainHand();
      if (weapon != null && !weapon.isEmpty()) {
        target.setCooldown(weapon.type(), (int) Math.round(byLevel(getConfig().playerCooldownSecondsByLevel, level) * 20D));
      }
    } else if (!TargetRules.isBoss(attacker)) {
      attacker.addEffect(EffectInstance.of(SLOWNESS, reel, getConfig().slownessAmplifier));
      attacker.addEffect(EffectInstance.of(WEAKNESS, reel, getConfig().weaknessAmplifier));
    }
    addStat(player, "axes.splinter-guard.catches", 1);
    show(player, attacker);
    return Outcome.QUIET;
  }

  /** Fills the attacker's shred to the cap at once: Sundering Cleave's at the player's level, or Sunder's without it. */
  private void shred(PlayerRef player, LivingRef attacker) {
    SunderingCleave rules = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    if (rules == null) {
      return;
    }
    int level = rules.getActiveLevel(player);
    rules.applyStacks(player, attacker, level > 0 ? rules.getMaxStacks(level) : Integer.MAX_VALUE, getConfig().shredTicks);
  }

  /** Once per attacker per interval: true and stamped when this attacker is free to splinter again. */
  private boolean ready(PlayerRef player, LivingRef attacker) {
    long now = System.currentTimeMillis();
    Map<UUID, Long> mine = caught.computeIfAbsent(player.uuid(), (UUID ignored) -> new ConcurrentHashMap<>());
    mine.values().removeIf((Long at) -> now - at >= getConfig().perAttackerMillis);
    return mine.putIfAbsent(attacker.uuid(), now) == null;
  }

  private long mirrorWindow(PlayerRef player) {
    MirrorGuard mirror = PairAbility.owned(MirrorGuard.ID, MirrorGuard.class);
    return mirror == null ? 0L : mirror.windowMillis(player);
  }

  private int reelTicks(int level) {
    return (int) Math.round(byLevel(getConfig().reelSecondsByLevel, level) * 20D);
  }

  private void show(PlayerRef player, LivingRef attacker) {
    Loc contact = FxAnchors.contact(attacker, player.location());
    Loc shield = FxAnchors.shield(player, Hand.OFF_HAND);
    FxArgs args = FxArgs.builder().vector("contact", contact.position()).number("height", attacker.height()).build();
    Fx.cue(this, player, new FxCue(AxesDeclarations.CUE_SPLINTER_GUARD, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fallback) -> fallback
            .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(Id.minecraft("stripped_oak_log"))),
                10, shield.x() - player.location().x(), shield.y() - player.location().y(), shield.z() - player.location().z(),
                0.2D, 0.15D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 1.0F, Sounds.BLOCK_ANVIL_LAND, 0.4F, 1.8F));
  }

  /** The attacker of a timed block. */
  private record Catch(LivingRef attacker) {
  }

  @ConfigDescription("A melee hit blocked just as you raise your shield fully shreds the attacker's armor; mobs reel and a player's weapon goes on cooldown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long after raising the shield a hit still counts as timed, in milliseconds. Mirror Guard's window is used when longer.", impact = "Higher values make the timing easier.")
    long windowMillis = 400L;
    @ConfigDoc(value = "Reel time for mobs in seconds at levels 1, 2 and 3.", impact = "Higher values keep them slowed and weakened longer.")
    double[] reelSecondsByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Seconds a player attacker's main-hand item goes on cooldown at levels 1, 2 and 3.", impact = "Higher values keep their weapon down longer.")
    double[] playerCooldownSecondsByLevel = {1D, 1.5D, 2D};
    @ConfigDoc(value = "Time before the same attacker can be splintered again, in milliseconds.", impact = "Higher values stop chained reels.")
    long perAttackerMillis = 4000L;
    @ConfigDoc(value = "Slowness amplifier on a reeling mob; 3 is Slowness IV.", impact = "Higher values slow them more.")
    int slownessAmplifier = 3;
    @ConfigDoc(value = "Weakness amplifier on a reeling mob; 1 is Weakness II.", impact = "Higher values weaken them more.")
    int weaknessAmplifier = 1;
    @ConfigDoc(value = "How long the full shred lasts, in ticks.", impact = "Higher values keep the armor open longer.")
    long shredTicks = 120L;
    @ConfigDoc(value = "Least alignment between your look and the attacker for the timed block to count.", impact = "Higher values need a squarer guard.")
    double minFacingAlignment = 0.15D;
  }
}
