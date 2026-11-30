package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryShield;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedMeditation;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Unarmed, second ability: while you Meditate, the pulses that build your absorption also put food
 * back, so Hungry Shield refills as you rest.
 */
public final class GroundedBreath extends PairAbility<GroundedBreath.Config> {
  private static final int FULL = 20;
  private static final double STILL_SQUARED = 0.01D;
  private final Map<UUID, Breath> breaths = new ConcurrentHashMap<>();

  public GroundedBreath(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bread"));
    setInterval(1000);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().pulsesPerFoodByLevel, level), 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  protected boolean usesLearnerBoundTicking() {
    return true;
  }

  @Override
  public void onTick() {
    for (PlayerProfile learner : learnedCandidates(System.currentTimeMillis())) {
      PlayerRef player = learner.player();
      if (player != null) {
        withPlayerThread(player, () -> breathe(player));
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    breaths.remove(e.player().uuid());
  }

  private void breathe(PlayerRef player) {
    Loc at = player.location();
    Breath last = breaths.get(player.uuid());
    boolean meditating = getActiveLevel(player) > 0 && player.isSneaking()
        && !ItemKinds.isItem(player.inventory().mainHand()) && !ItemKinds.isItem(player.inventory().offHand())
        && HerbalismParts.level(UnarmedMeditation.ID, player) > 0
        && HerbalismParts.level(HerbalismHungryShield.ID, player) > 0;
    if (!meditating || last == null || !at.sameWorld(last.at()) || at.distanceSquared(last.at()) > STILL_SQUARED) {
      breaths.put(player.uuid(), new Breath(at, 0));
      return;
    }
    int pulses = last.pulses() + 1;
    breaths.put(player.uuid(), new Breath(at, pulses));
    if (pulses >= byLevel(getConfig().pulsesPerFoodByLevel, getActiveLevel(player)) && player.foodLevel() < FULL) {
      breaths.put(player.uuid(), new Breath(at, 0));
      fire(player, null, at, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (player.foodLevel() >= FULL) {
      return Outcome.MISSED;
    }
    player.setFoodLevel(Math.min(FULL, player.foodLevel() + getConfig().foodPerRefill));
    fx(player.location().add(0D, 1D, 0D), FxPriority.AMBIENT, FxKind.AESTHETIC, player)
        .particle(Particles.COMPOSTER, 4, 0, 0.3D, 0, 0.3D, 0.02D);
    return Outcome.INSTANT;
  }

  private record Breath(Loc at, int pulses) {
  }

  @ConfigDescription("While you Meditate, the pulses also put food back for Hungry Shield.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Meditation pulses for each food refill at levels 1, 2 and 3.", impact = "Lower values refill food faster while meditating.")
    int[] pulsesPerFoodByLevel = {3, 2, 1};
    @ConfigDoc(value = "Food each refill puts back.", impact = "Higher values refill more per pulse.")
    int foodPerRefill = 1;
  }
}
