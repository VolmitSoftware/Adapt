package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterSnares;
import art.arcane.adapt.content.adaptation.kinetics.KineticsChargeLance;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.adaptation.kinetics.upgraded.Lancer;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.Roots;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;

/**
 * Kinetics leading Hunter, third ability: a spear hit that pins also stakes one of your snares under the target. It is
 * rooted, the stake roots the next creatures to cross it, and your next spear hit on a rooted creature is a full charge.
 */
public final class StakedSnare extends PairAbility<StakedSnare.Config> {
  static final Id CUE = Id.adapt("kinetics/staked_snare");
  private static final Id SLOWNESS = Id.minecraft("slowness");
  private static final Id ATTACH = Id.minecraft("block.tripwire.attach");
  private static final Id CLICK = Id.minecraft("block.tripwire.click_on");
  private final Map<UUID, List<Stake>> stakes = playerState();
  private final BiConsumer<PlayerRef, LivingRef> caught = this::caught;

  public StakedSnare(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
    requires(KineticsImpalePin.ID);
    HunterSnares.CATCH_LISTENERS.add(caught);
  }

  @Override
  public void unregister() {
    HunterSnares.CATCH_LISTENERS.remove(caught);
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().rootTicksByLevel, level) * 50D, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().stakeTicksByLevel, level) * 50D, 0), 2);
    statLore(v, Format.f(byLevel(getConfig().catchesByLevel, level), 0), 3);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || AbilityDamage.dealing() || e.damage() <= 0D) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat == null || !KineticsKit.pins(combat.attacker(), combat.target()) || snareSlot(combat.attacker()) < 0) {
      return;
    }
    LivingRef target = combat.target();
    if (!(target instanceof PlayerRef) && (!HunterSnares.rootable(target) || TargetRules.claimed(target))) {
      return;
    }
    fire(combat.attacker(), target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    if (target == null || !TargetRules.harmable(this, p, target) || snareSlot(p) == -2) {
      return Outcome.MISSED;
    }
    Config c = getConfig();
    int level = use.level();
    if (target instanceof PlayerRef rival) {
      rival.addEffect(EffectInstance.of(SLOWNESS, byLevel(c.playerSlowTicksByLevel, level), c.playerSlowAmplifier));
    } else if (!Roots.apply(this, target, byLevel(c.rootTicksByLevel, level), p, 0D)) {
      return Outcome.MISSED;
    } else {
      grantCharge(p, target, byLevel(c.rootTicksByLevel, level));
    }
    spendSnare(p);
    Loc feet = target.location();
    boolean staked = stake(p, feet, level, !(target instanceof PlayerRef));
    addStat(p, "kinetics.staked-snare.stakes", 1);
    cue(feet, new FxCue(CUE, KineticsKit.args(this).integer("phase", 0).flag("staked", staked)
            .integer("ticks", staked ? byLevel(c.stakeTicksByLevel, level) : byLevel(c.rootTicksByLevel, level))
            .id("block", KineticsKit.ground(target).type()).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .particle(Particles.blockCrack(KineticsKit.ground(target).state()), 6, 0D, 0.1D, 0D, 0.2D, 0.05D)
            .particle(Particles.CRIT, 4, 0D, 0.2D, 0D, 0.2D, 0.02D)
            .sound(ATTACH, 0.8F, 1.0F));
    return Outcome.QUIET;
  }

  /** The live stakes the player has set, oldest first; expired ones are dropped as they are read. */
  int liveStakes(PlayerRef p) {
    List<Stake> mine = stakes.get(p.uuid());
    if (mine == null) {
      return 0;
    }
    long now = System.currentTimeMillis();
    mine.removeIf((Stake stake) -> stake.until() <= now || stake.catches()[0] <= 0);
    return mine.size();
  }

  /** A creature target stands on its own stake and spends the first catch, so it is added on top. */
  private boolean stake(PlayerRef p, Loc feet, int level, boolean overCreature) {
    Config c = getConfig();
    HunterSnares snares = HunterSnares.of(p);
    if (snares == null || liveStakes(p) >= c.maxStakes) {
      return false;
    }
    int catches = byLevel(c.catchesByLevel, level) + (overCreature ? 1 : 0);
    int life = byLevel(c.stakeTicksByLevel, level);
    if (!snares.stake(p, feet, catches, life, c.crossRootTicks)) {
      return false;
    }
    stakes.computeIfAbsent(p.uuid(), (UUID id) -> new CopyOnWriteArrayList<>())
        .add(new Stake(feet, System.currentTimeMillis() + life * 50L, new int[]{catches}));
    return true;
  }

  /** A creature a snare caught next to one of the player's stakes: it counts as rooted for a full charge. */
  private void caught(PlayerRef p, LivingRef creature) {
    List<Stake> mine = stakes.get(p.uuid());
    if (mine == null || creature instanceof PlayerRef || getActiveLevel(p) <= 0) {
      return;
    }
    double radius = getConfig().stakeRadius;
    for (Stake stake : mine) {
      if (stake.until() > System.currentTimeMillis() && stake.catches()[0] > 0 && stake.at().sameWorld(creature.location())
          && stake.at().distanceSquared(creature.location()) <= radius * radius) {
        stake.catches()[0]--;
        grantCharge(p, creature, getConfig().crossRootTicks);
        cue(stake.at(), new FxCue(CUE, KineticsKit.args(this).integer("phase", 1).build()),
            FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
                .particle(Particles.CRIT, 4, 0D, 0.2D, 0D, 0.2D, 0.02D)
                .sound(CLICK, 0.8F, 0.9F));
        return;
      }
    }
  }

  /** Charge Lance reads the speed grant; Lancer, which stands in for it once Kinetics is mutated, reads its own. */
  private void grantCharge(PlayerRef p, LivingRef target, int ticks) {
    long window = ticks * 50L + getConfig().chargeGraceMillis;
    KineticsChargeLance.overrideSpeed(p, target.uuid(), getConfig().fullChargeSpeed, System.currentTimeMillis() + window);
    Lancer lancer = PairAbility.owned(Lancer.ID, Lancer.class);
    if (lancer != null && lancer.isEnabled() && lancer.getActiveLevel(p) > 0) {
      lancer.creditCharge(p, window);
    }
  }

  /** The inventory slot of the first snare the player carries, -1 for the off hand only, -2 for none. */
  private static int snareSlot(PlayerRef p) {
    PlayerInventoryRef inventory = p.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      if (HunterSnares.isSnareItem(inventory.item(slot))) {
        return slot;
      }
    }
    return HunterSnares.isSnareItem(inventory.offHand()) ? -1 : -2;
  }

  private static void spendSnare(PlayerRef p) {
    int slot = snareSlot(p);
    PlayerInventoryRef inventory = p.inventory();
    if (slot == -2) {
      return;
    }
    ItemRef item = slot == -1 ? inventory.offHand() : inventory.item(slot);
    ItemRef rest = item.amount() <= 1 ? AdaptApi.platform().host().items().empty() : item.copyWithAmount(item.amount() - 1);
    if (slot == -1) {
      inventory.setOffHand(rest);
    } else {
      inventory.setItem(slot, rest);
    }
  }

  /** One stake: where it stands, when it ends and the catches it has left. */
  private record Stake(Loc at, long until, int[] catches) {
  }

  @ConfigDescription("Spear hits that pin stake one of your snares under the target, rooting it and the next creatures to cross. Rooted targets take a full charge.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Root on the staked target at levels 1, 2 and 3, in ticks.", impact = "Higher values hold it longer.")
    int[] rootTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Time the stake stays at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the trap up longer.")
    int[] stakeTicksByLevel = {120, 160, 200};
    @ConfigDoc(value = "Creatures the stake roots after the target at levels 1, 2 and 3.", impact = "Higher values catch more of a pack.")
    int[] catchesByLevel = {1, 2, 3};
    @ConfigDoc(value = "Root on each creature that crosses the stake, in ticks.", impact = "Higher values hold crossers longer.")
    int crossRootTicks = 30;
    @ConfigDoc(value = "Most stakes one player keeps at once.", impact = "Higher values let more traps stand.")
    int maxStakes = 2;
    @ConfigDoc(value = "Slowness on a player target at levels 1, 2 and 3, in ticks.", impact = "Higher values slow players longer.")
    int[] playerSlowTicksByLevel = {20, 30, 40};
    @ConfigDoc(value = "Amplifier of the slowness on a player target; 2 is Slowness III.", impact = "Higher values slow players more.")
    int playerSlowAmplifier = 2;
    @ConfigDoc(value = "Charge Lance speed the next spear hit on a rooted creature counts, in blocks per tick.", impact = "Higher values reach the charge cap more surely.")
    double fullChargeSpeed = 4D;
    @ConfigDoc(value = "Time after a root ends that its full charge may still be used, in milliseconds.", impact = "Higher values leave more time to step in.")
    long chargeGraceMillis = 500L;
    @ConfigDoc(value = "Distance from a stake at which a caught creature counts as caught by it, in blocks.", impact = "Higher values match catches farther from the stake.")
    double stakeRadius = 2D;
  }
}
