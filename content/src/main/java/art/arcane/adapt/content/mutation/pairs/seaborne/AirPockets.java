package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Seaborne leading Herbalism, third ability: cut sea plants to catch your breath and keep diving. */
public final class AirPockets extends PairAbility<AirPockets.Config> {
  private static final ParticleSpec BUBBLE_COLUMN_UP = ParticleSpec.of(Id.minecraft("bubble_column_up"));
  private static final int TICKS_PER_BUBBLE = 30;
  private static final Set<Id> SEA_PLANTS = Set.of(Id.minecraft("seagrass"), Id.minecraft("tall_seagrass"),
      Id.minecraft("kelp"), Id.minecraft("kelp_plant"));

  public AirPockets(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("seagrass"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().bubblesByLevel, level), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !SEA_PLANTS.contains(e.block().type()) || getActiveLevel(player) <= 0 || !player.isInWater()
        || player.remainingAir() >= player.maximumAir()) {
      return;
    }
    fire(player, null, e.block().center(), Mutations.farmed(e.block()));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int air = player.remainingAir();
    int next = Math.min(player.maximumAir(), air + byLevel(getConfig().bubblesByLevel, use.level()) * TICKS_PER_BUBBLE);
    if (next <= air) {
      return Outcome.MISSED;
    }
    player.setRemainingAir(next);
    player.addEffect(EffectInstance.of(Id.minecraft("water_breathing"), byLevel(getConfig().breathTicksByLevel, use.level()), 0));
    Fx.cue(this, use.center(), new FxCue(SeaborneDeclarations.Cues.AIR_RISE, FxArgs.builder()
            .entity("target", player.uuid()).integer("count", byLevel(getConfig().bubblesByLevel, use.level())).build()),
        FxPriority.TRANSITION, FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .column(BUBBLE_COLUMN_UP, 4, 0.8D)
            .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Cut wild kelp or seagrass underwater to recover air and gain Water Breathing. Rank III refills ten bubbles and gives you fifteen seconds to explore.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Ticks of Water Breathing after recovering air from a plant.", impact = "Longer durations give divers more time to swim between plants.")
    int[] breathTicksByLevel = {100, 200, 300};
    @ConfigDoc(value = "Air bubbles given back per sea plant at levels 1, 2 and 3; a full bar holds 10.", impact = "Higher values let you stay under longer while you cut.")
    int[] bubblesByLevel = {3, 6, 10};
  }
}
