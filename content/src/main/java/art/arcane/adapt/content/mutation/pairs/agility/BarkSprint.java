package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.viewer.HudWidgets;
import art.arcane.adapt.api.viewer.ScreenPort;
import art.arcane.adapt.content.adaptation.agility.motion.AgilityMotionIds;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerToggleSprintEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Axes, second ability: ending a sprint with an axe in hand hardens the Armor-Up plating you built into
 * Bark Hide absorption for a while instead of letting it drain away.
 */
public final class BarkSprint extends PairAbility<BarkSprint.Config> {
  private static final Id CUE = Id.adapt("agility/bark_plates");
  private static final Id BARK_PLATES = LayerLook.declare(Id.adapt("agility/bark_plates"), LayerLook.tint(Id.minecraft("oak_log"), 0xCC8A6A44).withCount());
  private static final String SLOT = "bark-sprint";
  private static final Id OAK_WOOD = Id.minecraft("oak_wood");

  public BarkSprint(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("oak_log"));
    needs(PlatformNeed.attribute(Attributes.MAX_ABSORPTION));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().armorPerPointByLevel, level), 0), 1);
    statLore(v, Format.f(byLevel(getConfig().maxAbsorptionByLevel, level), 0), 2);
  }

  /** Reads the plating before Armor-Up's own handler starts draining it. */
  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerToggleSprintEvent e) {
    PlayerRef player = e.player();
    if (!e.isSprinting() && getActiveLevel(player) > 0 && ItemKinds.isAxe(player.inventory().mainHand())
        && AgilityMoves.armorUpArmor(player) > 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double points = Math.min(byLevel(getConfig().maxAbsorptionByLevel, use.level()),
        Math.floor(AgilityMoves.armorUpArmor(player) / byLevel(getConfig().armorPerPointByLevel, use.level())));
    if (points < 1D) {
      return Outcome.MISSED;
    }
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.MAX_ABSORPTION, points,
        AttributeOperation.ADD_VALUE, getConfig().barkTicks);
    player.setAbsorption(Math.max(player.absorption(), points));
    if (LayerPort.current().available()) {
      LayerPort.current().hide(player, AgilityMotionIds.LAYER_WIND_PLATES);
      LayerPort.current().show(player, LayerSpec.of(BARK_PLATES).value((int) points).forTicks((int) getConfig().barkTicks));
    }
    ScreenPort.current().hud(player, HudWidgets.HEARTS, FxArgs.builder()
        .text(HudWidgets.LABEL, "bark")
        .flag(HudWidgets.ABSORPTION, true)
        .integer(HudWidgets.TICKS, (int) getConfig().barkTicks)
        .build());
    cue(player.location().add(0D, 1D, 0D), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.blockCrack(AdaptApi.platform().host().items().blockState(OAK_WOOD)), 8, 0.3D, 0.6D, 0.3D, 0.02D, 0D)
        .sound(Sounds.BLOCK_WOOD_PLACE, 0.6F, 0.8F));
    return Outcome.lasting(player, (int) getConfig().barkTicks);
  }

  @ConfigDescription("Ending a sprint with an axe turns Armor-Up plating into Bark Hide absorption.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor-Up armor that makes one absorption point at levels 1, 2 and 3.", impact = "Lower values turn plating into more absorption.")
    double[] armorPerPointByLevel = {3D, 2D, 1D};
    @ConfigDoc(value = "Most absorption one sprint hardens into at levels 1, 2 and 3.", impact = "Higher values give a thicker hide.")
    double[] maxAbsorptionByLevel = {4D, 6D, 8D};
    @ConfigDoc(value = "Ticks the hide lasts.", impact = "Higher values keep the absorption longer.")
    long barkTicks = 200L;

    public Config() {
      cooldownMillisByLevel = new long[]{20_000L, 15_000L, 10_000L};
    }
  }
}
