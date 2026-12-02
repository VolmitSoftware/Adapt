package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.BrewingRecipe;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.item.Potions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.brewing.BrewResults;
import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.content.skill.BrewingDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Brewing leading Swords, second ability: Strength and flint brew whetstone oil, and drinking it sharpens your held
 * sword as Whetstone Ritual does, with no grindstone and no levels.
 */
public final class WhetstoneOil extends PairAbility<WhetstoneOil.Config> {
  public static final Id SHEEN = LayerLook.declare(Id.adapt("brewing/whetstone_sheen"), LayerLook.item(LayerLook.Anchor.HAND));
  static final DataKey<Byte> OIL = DataKey.adapt("whetstone_oil", DataCodecs.BYTE);
  private static final String SLOT = "oil";

  public WhetstoneOil(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("flint"));
    ItemRef oil = BrewResults.result(AdaptIds.Potions.WHETSTONE_OIL, () -> Potions.of(Potions.Type.REGULAR)
        .setName(Text.key(PairMessages.signatureKey(slot) + ".name").resolve()).setColor(Rgb.of(0xB8B8A0)).build());
    oil.data().set(OIL, (byte) 1);
    registerBrewingRecipe(new BrewingRecipe(Id.adapt("brewing-whetstone-oil"), Id.minecraft("flint"),
        Potions.vanilla(Potions.Type.REGULAR, Id.minecraft("strength")), oil, 400, 20));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(getConfig().attackDamage, 1), 1);
    statLore(v, Format.duration(byLevel(getConfig().sharpMillisByLevel, level), 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || !e.item().data().has(OIL) || getActiveLevel(player) <= 0
        || !ItemKinds.isSword(player.inventory().mainHand())) {
      return;
    }
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long millis = byLevel(getConfig().sharpMillisByLevel, use.level());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SLOT, Attributes.ATTACK_DAMAGE,
        getConfig().attackDamage, AttributeOperation.ADD_VALUE, millis / 50L);
    HudStatus.duration(player.uuid(), this, System.currentTimeMillis(), millis);
    Brews.mark(player, AdaptIds.Potions.WHETSTONE_OIL, (int) (millis / 50L), 1);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(SHEEN).item(player.inventory().mainHand()).forTicks((int) (millis / 50L)));
    }
    cue(player, new FxCue(BrewingDeclarations.Cues.OIL_SHEEN,
            FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.TRANSITION,
        FxKind.AESTHETIC, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 14, 0.3D, 0.4D, 0.3D, 0.2D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Strength and flint brew whetstone oil that sharpens your held sword when you drink it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the sharpening lasts at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the sword sharp longer.")
    long[] sharpMillisByLevel = {120_000L, 180_000L, 240_000L};
    @ConfigDoc(value = "Attack damage the sharpening adds, as one tier of Whetstone Ritual.", impact = "Higher values make sharpened hits stronger.")
    double attackDamage = 3D;
  }
}
