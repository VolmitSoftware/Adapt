package art.arcane.adapt.content.mutation.pairs.chronos;

import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.chronos.ChronosFidelity;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Chronos leading Agility, third ability: an Hourglass Guard save puts you at a share of Wind Up's top speed and
 * gives you Armor-Up's sprint armor at once, both for a few seconds.
 */
public final class EscapeHour extends GuardSave<EscapeHour.Config> {
  private static final Id CUE = Id.adapt("chronos/escape_hour");
  private static final Id TRAIL_CUE = Id.adapt("chronos/escape_hour_trail");
  private static final String SPEED_SLOT = "escape-speed";
  private static final String ARMOR_SLOT = "escape-armor";

  public EscapeHour(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sugar"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().fillByLevel, level) * getConfig().topSpeedBonus, 0), 1);
    statLore(v, Format.f(byLevel(getConfig().armorByLevel, level), 0), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(player, getId().toString(), SPEED_SLOT, Attributes.MOVEMENT_SPEED,
        byLevel(getConfig().fillByLevel, use.level()) * getConfig().topSpeedBonus,
        AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().durationTicks);
    attributes.applyTimed(player, getId().toString(), ARMOR_SLOT, Attributes.ARMOR,
        byLevel(getConfig().armorByLevel, use.level()), AttributeOperation.ADD_VALUE, getConfig().durationTicks);
    cue(player.location(), FxCue.of(CUE), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter cueFx) -> {
      cueFx.sound(Sounds.ITEM_ARMOR_EQUIP_LEATHER, 0.6F, 1.4F);
      ChronosCues.sandRig(this, player.location(), player, 0.4D, 1.4D);
    });
    FxAttach trail = Fx.attach(this, player, FxCue.of(TRAIL_CUE), FxKind.AESTHETIC, player);
    if (trail.active() && !AdaptApi.scheduler().runEntity(player, trail::end, Math.max(1L, getConfig().durationTicks),
        trail::end)) {
      trail.end();
    }
    ChronosFidelity.layer(player, ChronosFidelity.SHIMMER_LAYER, 1, ChronosFidelity.CHRONO, getConfig().durationTicks);
    return Outcome.lasting(player, getConfig().durationTicks);
  }

  @ConfigDescription("An Hourglass Guard save fills Wind Up toward its top speed and grants Armor-Up's armor.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the top speed reached at once at levels 1, 2 and 3.", impact = "Higher values make the escape faster.")
    double[] fillByLevel = {0.5D, 0.75D, 1D};
    @ConfigDoc(value = "Movement speed bonus at a full Wind Up, as a share of base speed.", impact = "Higher values make the full escape faster.")
    double topSpeedBonus = 0.5D;
    @ConfigDoc(value = "Armor points granted at levels 1, 2 and 3.", impact = "Higher values soak more of the next hits.")
    double[] armorByLevel = {2D, 4D, 6D};
    @ConfigDoc(value = "Ticks the speed and armor last.", impact = "Higher values keep the escape going longer.")
    int durationTicks = 80;
  }
}
