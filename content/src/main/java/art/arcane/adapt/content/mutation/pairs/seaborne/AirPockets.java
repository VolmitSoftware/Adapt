package art.arcane.adapt.content.mutation.pairs.seaborne;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.AxeFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBreakEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;

/** Seaborne leading Herbalism, third ability: cutting sea plants underwater gives back air. */
public final class AirPockets extends PairAbility<AirPockets.Config> {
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

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBreakEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !SEA_PLANTS.contains(e.block().type()) || getActiveLevel(player) <= 0 || !player.isInWater()
        || player.remainingAir() >= player.maximumAir()) {
      return;
    }
    fire(player, null, e.block().location(), Mutations.farmed(e.block()));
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
    AxeFidelity.cue(this, player.location(), SeaborneDeclarations.Cues.AIR_RISE,
        FxArgs.builder().entity("target", player.uuid()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        () -> fx(player.eyeLocation(), FxPriority.TRANSITION, FxKind.AESTHETIC, player)
        .column(Particles.BUBBLE, 4, 0.6D)
        .sound(Sounds.ENTITY_PLAYER_SPLASH, 0.3F, 1.6F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Breaking seagrass or kelp underwater gives back air.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Air bubbles given back per sea plant at levels 1, 2 and 3; a full bar holds 10.", impact = "Higher values let you stay under longer while you cut.")
    int[] bubblesByLevel = {1, 2, 3};
  }
}
