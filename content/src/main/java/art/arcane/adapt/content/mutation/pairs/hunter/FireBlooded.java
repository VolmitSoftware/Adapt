package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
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
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.adaptation.nether.upgraded.Hellwalker;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/**
 * Hunter leading Nether, first ability: lava and magma damage, which the hunter adaptations ignore, count as a hit for
 * Blood Frenzy, so standing in flame keeps its regeneration, strength and speed running.
 */
public final class FireBlooded extends PairAbility<FireBlooded.Config> {
  private static final Id HEARTBEAT = Id.minecraft("entity.warden.heartbeat");

  private final Map<UUID, Long> counted = playerState();

  public FireBlooded(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("magma_cream"));
    requires(BloodFrenzy.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().intervalMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void on(EntityDamageEvent e) {
    if ((e.cause() != DamageCause.LAVA && e.cause() != DamageCause.HOT_FLOOR)
        || !(e.entity() instanceof PlayerRef player) || (e.isCancelled() && HunterKit.level(player, Hellwalker.ID) <= 0)
        || getActiveLevel(player) <= 0 || !HunterKit.reacts(player, BloodFrenzy.ID)) {
      return;
    }
    kindle(player, e, false);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void hunt(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef hunter && e.entity() instanceof LivingRef monster
        && monster.fireTicks() > 0 && e.finalDamage() > 0D && monster.has(EntityTrait.MONSTER)
        && getActiveLevel(hunter) > 0 && HunterKit.reacts(hunter, BloodFrenzy.ID) && canDamageTarget(hunter, monster)) {
      kindle(hunter, e, Mutations.farmed(hunter, monster));
    }
  }

  private void kindle(PlayerRef player, EntityDamageEvent e, boolean farmed) {
    long now = System.currentTimeMillis();
    Long last = counted.get(player.uuid());
    if ((last == null || now - last >= byLevel(getConfig().intervalMillisByLevel, getActiveLevel(player)))
        && fire(player, null, null, farmed, e)) {
      counted.put(player.uuid(), now);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    BloodFrenzy frenzy = PairAbility.owned(BloodFrenzy.ID, BloodFrenzy.class);
    if (e == null || frenzy == null) {
      return Outcome.MISSED;
    }
    if (e instanceof EntityDamageByEntityEvent hit && hit.entity() instanceof LivingRef monster) {
      if (!frenzy.trigger(use.player(), monster, 1D, false)) {
        return Outcome.MISSED;
      }
    } else if (!frenzy.frenzy(use.player(), use.player().health() / use.player().maxHealth(), BloodFrenzy.Cause.STRUCK, true)) {
      return Outcome.MISSED;
    }
    cue(use.player(), FxCue.of(HunterPairCues.FIRE_BLOODED), FxPriority.TRANSITION, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> emitter
            .particle(Particles.FLAME, 4, 0D, 0.1D, 0D, 0.3D, 0.01D)
            .sound(HEARTBEAT, 0.5F, 1.0F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Strike a burning wild monster to start Blood Frenzy. Lava and magma also set it off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Shortest time between two burns that count as a hit at levels 1, 2 and 3, in milliseconds.", impact = "Lower values keep Blood Frenzy firing more often in flame.")
    long[] intervalMillisByLevel = {3_000L, 2_000L, 1_000L};
  }
}
