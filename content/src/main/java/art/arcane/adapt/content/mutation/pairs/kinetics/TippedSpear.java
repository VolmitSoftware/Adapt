package art.arcane.adapt.content.mutation.pairs.kinetics;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation.MeleeContext;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.kinetics.KineticsImpalePin;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.item.PotionContents;
import art.arcane.adapt.platform.value.Id;

import art.arcane.adapt.platform.value.Rgb;
import java.util.ArrayList;
import java.util.List;

/** Kinetics leading Brewing, second ability: an Impale Pin hit spends a tipped arrow to give the target its effect. */
public final class TippedSpear extends PairAbility<TippedSpear.Config> {
  private static final Id CUE_SPLASH = Id.adapt("kinetics/tipped_spear");
  private static final Id LAYER_TIP = LayerLook.declare(Id.adapt("kinetics/tipped_tip"), LayerLook.item(LayerLook.Anchor.HAND));
  private static final Rgb DEFAULT_TINT = new Rgb(56, 93, 198);
  private static final Id TIPPED_ARROW = Id.minecraft("tipped_arrow");

  public TippedSpear(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("tipped_arrow"));
    requires(KineticsImpalePin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().effectTicksByLevel, level) * 50D, 0), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSpear);
    if (combat != null && combat.attacker().inventory().first(TIPPED_ARROW) >= 0
        && KineticsKit.pins(combat.attacker(), combat.target())) {
      fire(combat.attacker(), combat.target(), combat.target().location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef p = use.player();
    LivingRef target = use.target();
    int slot = p.inventory().first(TIPPED_ARROW);
    if (target == null || slot < 0) {
      return Outcome.MISSED;
    }
    ItemRef arrow = p.inventory().item(slot);
    List<EffectInstance> effects = effects(arrow);
    if (effects.isEmpty()) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().effectTicksByLevel, use.level());
    Rgb tint = arrow.potionContents().map((PotionContents contents) -> contents.color()).orElse(DEFAULT_TINT);
    if (LayerPort.current().available()) {
      LayerPort.current().show(p, LayerSpec.of(LAYER_TIP).item(p.inventory().mainHand()).tint(tint).forTicks(40));
    }
    cue(target.location().add(0D, target.height() * 0.5D, 0D), new FxCue(CUE_SPLASH, KineticsKit.args(this).color("tint", tint).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> { });
    for (EffectInstance effect : effects) {
      target.addEffect(EffectInstance.of(effect.type(), ticks, effect.amplifier()));
    }
    if (arrow.amount() > 1) {
      arrow.setAmount(arrow.amount() - 1);
      p.inventory().setItem(slot, arrow);
    } else {
      p.inventory().clear(slot);
    }
    return Outcome.INSTANT;
  }

  private static List<EffectInstance> effects(ItemRef arrow) {
    List<EffectInstance> effects = new ArrayList<>();
    PotionContents contents = arrow.potionContents().orElse(null);
    if (contents == null) {
      return effects;
    }
    if (contents.potion() != null) {
      effects.addAll(AdaptApi.platform().host().registries().potionEffects(contents.potion()));
    }
    effects.addAll(contents.customEffects());
    return effects;
  }

  @ConfigDescription("A spear hit inside Impale Pin's band applies the effect of a tipped arrow from your inventory, using up the arrow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Effect length at levels 1, 2 and 3, in ticks.", impact = "Higher values keep the effect on longer.")
    int[] effectTicksByLevel = {60, 100, 160};

    public Config() {
      cooldownMillisByLevel = new long[]{6_000L, 5_000L, 4_000L};
    }
  }
}
