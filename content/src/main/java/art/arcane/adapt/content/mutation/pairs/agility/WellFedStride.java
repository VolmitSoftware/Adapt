package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Slipstream;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerMoveEvent;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.Map;
import java.util.UUID;

/**
 * Agility leading Herbalism, third ability: while your food bar is full, Slipstream's run builds faster, so a good meal
 * before a run gets you to top speed sooner.
 */
public final class WellFedStride extends PairAbility<WellFedStride.Config> {
  private static final Id CUE_WARM = Id.adapt("agility/well_fed_stride");
  private static final Rgb WARM = new Rgb(255, 170, 70);
  private static final String SLOT = "well-fed-stride";
  private final Map<UUID, Long> sampledAt = playerState();
  private final Map<UUID, Boolean> fed = playerState();

  public WellFedStride(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(Slipstream.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fasterByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerMoveEvent e) {
    PlayerRef player = e.player();
    if (!player.isSprinting()) {
      fed.remove(player.uuid());
      return;
    }
    long now = AgilityMoves.now();
    if (player.foodLevel() < getConfig().fullFood
        || now - sampledAt.getOrDefault(player.uuid(), Long.MIN_VALUE / 2) < getConfig().sampleTicks) {
      return;
    }
    int level = getActiveLevel(player);
    Slipstream stream = AgilityMoves.slipstream();
    int streamLevel = AgilityMoves.level(stream, player);
    if (level <= 0 || streamLevel <= 0) {
      return;
    }
    sampledAt.put(player.uuid(), now);
    double bonus = AgilityMoves.runBonus(player);
    double extra = Math.min(stream.getMaximumSpeedBonus(streamLevel) - bonus,
        bonus * byLevel(getConfig().fasterByLevel, level));
    if (extra <= 0.001D) {
      return;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MOVEMENT_SPEED, extra,
        AttributeOperation.ADD_MULTIPLIED_TOTAL, getConfig().sampleTicks * 2L);
    if (fed.put(player.uuid(), true) == null) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    cue(player, new FxCue(CUE_WARM, AgilityMoves.args(this).color("tint", WARM).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.HAPPY_VILLAGER, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A full food bar makes Slipstream's run build faster.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How much faster the run builds while fed at levels 1, 2 and 3, as a share.", impact = "Higher values reach top speed sooner.")
    double[] fasterByLevel = {0.2D, 0.3D, 0.4D};
    @ConfigDoc(value = "Food level that counts as full.", impact = "Lower values let a lighter meal count.")
    int fullFood = 20;
    @ConfigDoc(value = "Ticks between checks while you sprint.", impact = "Lower values follow your run closer but cost more.")
    long sampleTicks = 5L;
  }
}
