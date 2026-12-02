package art.arcane.adapt.content.mutation.pairs.discovery;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.fx.TradeLooks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;

/** Discovery leading Hunter, second ability: World Armor rises for a few seconds after you take a hit. */
public final class CorneredInStone extends PairAbility<CorneredInStone.Config> {
  private static final Rgb STONE_GREY = new Rgb(128, 128, 132);

  public CorneredInStone(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cobbled_deepslate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "+" + Format.f(bonus(level), 0), 1);
    statLore(v, Format.duration(getConfig().durationTicks * 50D, 0), 2);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (e.entity() instanceof PlayerRef player && e.damager() != null && !e.damager().uuid().equals(player.uuid())
        && getActiveLevel(player) > 0 && PairFinds.worldArmor(player) > 0D) {
      fire(player, null, player.location(), false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    AdaptAttributeService.get().applyTimed(player, getId().toString(), "armor", Attributes.ARMOR, bonus(use.level()),
        AttributeOperation.ADD_VALUE, getConfig().durationTicks);
    cue(player, new FxCue(DiscoveryDeclarations.CUE_ARMOR_MOTES, FxArgs.builder().color("tint", STONE_GREY).number("snap", 1D).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter emitter) -> TradeLooks.frameRig(this,
            player.location().add(0D, 0.9D, 0D), Vec3.UP, TradeLooks.Frame.GEM, 0.95D, 0.45D, 0D, 10,
            new Rgb(150, 170, 190), FxKind.AESTHETIC, player));
    return Outcome.lasting(player, getConfig().durationTicks);
  }

  double bonus(int level) {
    return Math.max(0D, byLevel(getConfig().armorByLevel, level));
  }

  @ConfigDescription("World Armor rises for a few seconds after you take a hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Armor points added at levels 1, 2 and 3.", impact = "Higher values make you harder to hurt after a hit.")
    double[] armorByLevel = {1D, 2D, 3D};
    @ConfigDoc(value = "How long the extra armor lasts, in ticks.", impact = "Higher values keep the armor up longer.")
    int durationTicks = 120;
  }
}
