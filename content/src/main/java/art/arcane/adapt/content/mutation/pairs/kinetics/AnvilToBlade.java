package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsExecutionersEdge;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Kinetics leading Swords, second ability: right after a smash, your next sword hit gets Executioner's Edge's bonus. */
public final class AnvilToBlade extends PairAbility<AnvilToBlade.Config> {
  private final Map<UUID, Long> smashedAt = playerState();

  public AnvilToBlade(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("wooden_sword"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().windowMillisByLevel, level), 1), 1);
    statLore(v, Format.pc(getConfig().bonus, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityAttemptSmashAttackEvent e) {
    PlayerRef p = KineticsKit.smasher(e);
    if (p != null && getActiveLevel(p) > 0) {
      smashedAt.put(p.uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || smashedAt.isEmpty() || !(e.damager() instanceof PlayerRef p)
        || !ItemKinds.isSword(p.inventory().mainHand())) {
      return;
    }
    Long at = smashedAt.remove(p.uuid());
    if (at != null && System.currentTimeMillis() - at <= byLevel(getConfig().windowMillisByLevel, getActiveLevel(p))
        && KineticsKit.learned(SwordsExecutionersEdge.ID, p) > 0) {
      fire(p, null, e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + getConfig().bonus));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Right after a mace smash lands, your next sword hit gets Executioner's Edge's bonus whatever the target's health.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Time after the smash the sword hit still counts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values leave longer to switch weapons.")
    long[] windowMillisByLevel = {1_000L, 1_500L, 2_000L};
    @ConfigDoc(value = "Executioner's Edge bonus the hit gets, as a share of its damage.", impact = "Higher values make the follow-up hit harder.")
    double bonus = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 8_000L, 8_000L};
    }
  }
}
