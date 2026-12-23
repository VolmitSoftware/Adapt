package art.arcane.adapt.content.mutation.pairs.taming;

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
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.hunter.HunterTrophies;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TamingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Taming leading Hunter, first ability: a pet's bite that leaves a mob badly wounded starts your Stalker's Trail blood
 * trail on it, and a pet's kill can roll your Stalker's Trail trophies as a precise kill.
 */
public final class HoundsQuarry extends PairAbility<HoundsQuarry.Config> {
  private static final Rgb TRAIL = Rgb.of(0xB3202A);
  private static final int TRAIL_TICKS = 200;
  private static final int MAX_TRACKED = 64;

  public HoundsQuarry(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().woundShareByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().trophyRollByLevel, level), 0), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    LivingRef pet = PetEvents.biter(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || !(e.entity() instanceof LivingRef victim) || victim instanceof PlayerRef
        || getActiveLevel(owner) <= 0 || trail(owner) == null) {
      return;
    }
    double share = byLevel(getConfig().woundShareByLevel, getActiveLevel(owner));
    if (HunterWounds.isWounded(victim.health() - e.finalDamage(), victim.maxHealth(), share)) {
      GuardFx.outline("taming-hounds-quarry", owner, victim, TRAIL, TRAIL_TICKS);
      fire(owner, victim, victim.location(), false, e);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    if (e.platformCancelled() || e.entity() instanceof PlayerRef) {
      return;
    }
    LivingRef pet = PetEvents.killer(e);
    PlayerRef owner = PetEvents.owner(pet);
    if (owner == null || !PetEvents.petKill(e, owner) || getActiveLevel(owner) <= 0 || trail(owner) == null) {
      return;
    }
    fire(owner, e.entity(), e.entity().location(), Mutations.farmed(owner, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    StalkersTrail trail = trail(use.player());
    EntityDeathEvent death = context(EntityDeathEvent.class);
    LivingRef victim = death == null ? use.target() : death.entity();
    if (trail == null || victim == null) {
      return Outcome.MISSED;
    }
    int trailLevel = trail.getActiveLevel(use.player());
    if (death == null) {
      return trail.wounds.mark(use.player(), victim, trail.getTrailDurationTicks(trailLevel),
          trail.getTrackingRange(trailLevel), MAX_TRACKED) ? Outcome.INSTANT : Outcome.MISSED;
    }
    ThreadLocalRandom random = ThreadLocalRandom.current();
    if (random.nextDouble() >= byLevel(getConfig().trophyRollByLevel, use.level())) {
      return Outcome.MISSED;
    }
    HunterTrophies.DropOutcome outcome = HunterTrophies.decideDrops(random.nextDouble(), random.nextDouble(),
        trail.getTrophyChance(trailLevel), trail.getHeadChance(trailLevel));
    boolean dropped = false;
    if (outcome.trophy()) {
      death.drops().add(HunterTrophies.trophyDrop(victim.type(), trail.getTrophyAmount(trailLevel)));
      dropped = true;
    }
    ItemRef head = outcome.head() ? HunterTrophies.headDrop(victim.type(), !Mutations.farmed(use.player(), victim)) : null;
    if (head != null) {
      death.drops().add(head);
      dropped = true;
    }
    if (!dropped) {
      return Outcome.MISSED;
    }
    cue(victim.location().add(0, victim.height() * 0.5D, 0), new FxCue(TamingDeclarations.CUE_QUARRY_TROPHY, FxArgs.EMPTY),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
        .particle(Particles.VILLAGER_HAPPY, 8, 0, 0.2D, 0, 0.3D, 0));
    return Outcome.INSTANT;
  }

  private static @Nullable StalkersTrail trail(PlayerRef player) {
    StalkersTrail trail = PairAbility.owned(StalkersTrail.ID, StalkersTrail.class);
    return trail != null && trail.isEnabled() && trail.getActiveLevel(player) > 0 ? trail : null;
  }

  @ConfigDescription("Pet bites start your blood trail on badly wounded mobs, and pet kills can roll your trophies.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Health share at or below which a pet's bite starts the blood trail, at levels 1, 2 and 3.", impact = "Higher values start the trail on lighter wounds.")
    double[] woundShareByLevel = {0.5D, 0.6D, 0.75D};
    @ConfigDoc(value = "Chance a pet's kill rolls your trophies as a precise kill, at levels 1, 2 and 3.", impact = "Higher values roll trophies on more pet kills.")
    double[] trophyRollByLevel = {0.33D, 0.66D, 1D};
  }
}
