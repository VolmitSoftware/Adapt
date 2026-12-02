package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityAttemptSmashAttackEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Kinetics, second ability: experience from mobs your mace smash kills charges the off hand book.
 * Paper posts the smash attempt after the hit lands, so a kill's death comes first there; either order pairs up.
 */
public final class HeavyLessons extends PairAbility<HeavyLessons.Config> {
  private static final int MAX_TRACKED = 1024;
  private final Map<UUID, Long> smashed = new ConcurrentHashMap<>();
  private final Map<UUID, Kill> kills = new ConcurrentHashMap<>();

  public HeavyLessons(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("anvil"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().multiplierByLevel, level), 1), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    smashed.clear();
    kills.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (!e.smashes() || !(e.entity() instanceof PlayerRef player) || e.target() == null || getActiveLevel(player) <= 0) {
      return;
    }
    Kill kill = kills.remove(e.target().uuid());
    if (kill == null) {
      track(smashed, e.target().uuid(), System.currentTimeMillis());
    } else if (kill.killer().equals(player.uuid()) && fresh(kill.at())) {
      fire(player, null, kill.where(), kill.farmed(), kill);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Long at = smashed.remove(e.entity().uuid());
    if (killer == null || e.droppedExp() <= 0 || getActiveLevel(killer) <= 0
        || EnchantingPairKit.bookHand(killer, false, true) == null) {
      return;
    }
    Kill kill = new Kill(killer.uuid(), e.droppedExp(), e.entity().location(), Mutations.farmed(killer, e.entity()),
        System.currentTimeMillis());
    if (at == null) {
      track(kills, e.entity().uuid(), kill);
    } else if (fresh(at)) {
      fire(killer, null, kill.where(), kill.farmed(), kill);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Kill kill = context(Kill.class);
    if (kill == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(kill.experience() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    EnchantingPairKit.feedBook(this, kill.where().add(0, 0.5D, 0), player, Hand.OFF_HAND, AdaptParticles.IMPACT_RING, AdaptParticles.XP_GLINT, null,
        (FxEmitter fx) -> fx.particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D));
    return Outcome.INSTANT;
  }

  private boolean fresh(long at) {
    return System.currentTimeMillis() - at <= getConfig().windowMillis;
  }

  private static <V> void track(Map<UUID, V> tracked, UUID mob, V value) {
    if (tracked.size() > MAX_TRACKED) {
      tracked.clear();
    }
    tracked.put(mob, value);
  }

  private record Kill(UUID killer, int experience, Loc where, boolean farmed, long at) {
  }

  @ConfigDescription("Experience from mobs your mace smash kills charges the enchanted book in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of the kill's experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on smash kill charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Milliseconds between a smash and the kill for the kill to count.", impact = "Higher values count slower kills.")
    long windowMillis = 2_000L;
  }
}
