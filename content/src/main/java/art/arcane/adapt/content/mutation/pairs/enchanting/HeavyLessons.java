package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Enchanting leading Kinetics, second ability: experience from mobs your mace smash kills charges the off hand book. */
public final class HeavyLessons extends PairAbility<HeavyLessons.Config> {
  private final Map<UUID, Long> smashed = new ConcurrentHashMap<>();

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

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityAttemptSmashAttackEvent e) {
    if (e.smashes() && e.entity() instanceof PlayerRef player && e.target() != null && getActiveLevel(player) > 0) {
      if (smashed.size() > 1024) {
        smashed.clear();
      }
      smashed.put(e.target().uuid(), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    Long at = smashed.remove(e.entity().uuid());
    if (killer == null || at == null || System.currentTimeMillis() - at > getConfig().windowMillis || e.droppedExp() <= 0
        || getActiveLevel(killer) <= 0 || EnchantingPairKit.bookHand(killer, false, true) == null) {
      return;
    }
    fire(killer, null, e.entity().location(), Mutations.farmed(killer, e.entity()), e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDeathEvent e = context(EntityDeathEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int gain = (int) Math.round(e.droppedExp() * getConfig().chargePerExperience * byLevel(getConfig().multiplierByLevel, use.level()));
    PlayerRef player = use.player();
    if (!EnchantingPairKit.charge(player, Hand.OFF_HAND, Math.max(1, gain))) {
      return Outcome.MISSED;
    }
    fx(player.eyeLocation(), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.ENCHANT, 4, 0, 0, 0, 0.3D, 0.03D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("Experience from mobs your mace smash kills charges the enchanted book in your off hand.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Charge each point of the kill's experience gives before the level multiplier; 120 charge raises one enchantment a level.", impact = "Higher values fill books faster.")
    double chargePerExperience = 2D;
    @ConfigDoc(value = "Multiplier on smash kill charge at levels 1, 2 and 3.", impact = "Higher values fill books faster.")
    double[] multiplierByLevel = {2D, 3D, 4D};
    @ConfigDoc(value = "Milliseconds after a smash in which the kill still counts.", impact = "Higher values count slower kills.")
    long windowMillis = 2_000L;
  }
}
