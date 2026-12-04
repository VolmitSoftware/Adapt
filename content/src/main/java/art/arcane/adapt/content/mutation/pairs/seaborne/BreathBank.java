package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.player.PlayerProfile;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.seaborrne.SeaborneOxygen;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;

/** Seaborne leading Chronos, third ability: air past a full bar underwater is banked as stored time in your bottle. */
public final class BreathBank extends PairAbility<BreathBank.Config> {
  private final Map<UUID, Integer> spare = playerState();

  public BreathBank(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("glass_bottle"));
    requires(SeaborneOxygen.ID, ChronosTimeInABottle.ID);
    setInterval(1000L);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesPerSecondByLevel, level), 1);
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
        withPlayerThread(player, () -> bank(player));
      }
    }
  }

  void bank(PlayerRef player) {
    int level = getActiveLevel(player);
    if (level <= 0 || !player.isSwimming() || player.remainingAir() < player.maximumAir()
        || SeaborneKit.level(player, SeaborneOxygen.ID) <= 0 || SeaborneKit.level(player, ChronosTimeInABottle.ID) <= 0) {
      return;
    }
    int count = spare.merge(player.uuid(), 1, Integer::sum);
    if (count < byLevel(getConfig().bubblesPerSecondByLevel, level)) {
      return;
    }
    spare.remove(player.uuid());
    PlayerInventoryRef inventory = player.inventory();
    for (int slot = 0; slot < inventory.size(); slot++) {
      ItemRef stack = inventory.item(slot);
      if (stack == null || !ChronoTimeBottle.isBindableItem(stack)) {
        continue;
      }
      double stored = ChronoTimeBottle.getStoredSeconds(stack);
      if (stored >= getConfig().maxStoredSeconds) {
        continue;
      }
      ChronoTimeBottle.setStoredSeconds(stack, Math.min(getConfig().maxStoredSeconds, stored + 1D));
      inventory.setItem(slot, stack);
      SeaborneKit.flyTo(player, stack.copy(), player.eyeLocation().add(0D, 0.4D, 0D));
      cue(player.eyeLocation(), FxCue.of(SeaborneDeclarations.Cues.BREATH_BANK), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
          (FxEmitter fx) -> fx.particle(Particles.BUBBLE_POP, 3, 0D, 0D, 0D, 0.2D, 0D));
      return;
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    return Outcome.MISSED;
  }

  @ConfigDescription("Air you have past a full bar while swimming is not wasted: it goes into your Time in a Bottle as stored seconds.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Spare bubbles, one a second, banked per stored second at levels 1, 2 and 3.", impact = "Lower values fill the bottle faster.")
    int[] bubblesPerSecondByLevel = {4, 3, 2};
    @ConfigDoc(value = "Most seconds a bottle can hold from banked breath.", impact = "Higher values let breath fill bottles further.")
    double maxStoredSeconds = 600D;
  }
}
