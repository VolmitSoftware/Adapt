package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.AdaptParticles;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.ShockPort;
import art.arcane.adapt.api.world.ShockSpec;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

/**
 * Enchanting leading Kinetics, third ability: landing hard with a mace in hand after a smash that found nothing, the
 * Feather Falling on your boots counts for more.
 */
public final class FeatherboundBoots extends PairAbility<FeatherboundBoots.Config> {
  private static final Id FEATHER_FALLING = Id.minecraft("feather_falling");

  public FeatherboundBoots(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("feather"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().weightByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || e.damage() <= 0D || !(e.entity() instanceof PlayerRef player)
        || !ItemKinds.isMace(player.inventory().mainHand()) || getActiveLevel(player) <= 0 || feather(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    int feather = feather(use.player());
    if (e == null || feather <= 0) {
      return Outcome.MISSED;
    }
    double extra = feather * getConfig().cutPerLevel * (byLevel(getConfig().weightByLevel, use.level()) - 1D);
    e.setDamage(e.damage() * Math.max(0D, 1D - Math.min(getConfig().maximumCut, extra)));
    ShockPort shocks = ShockPort.current();
    if (shocks.available()) {
      shocks.shock(use.player().location(), new ShockSpec(1.5D + feather * 0.25D, 0.15D, 4, use.player()));
    }
    EnchantingCues.play(this, use.player().location(), EnchantingDeclarations.CUE_FEATHER_LAND,
        FxArgs.builder().flag("cushion", true).id("p", AdaptParticles.GUST.type()).integer("count", 4 + feather * 2).build(),
        FxPriority.TRANSITION, use.player(), (FxEmitter fx) -> fx
            .particle(Particles.CLOUD, 8, 0, 0.1D, 0, 0.3D, 0.02D));
    return Outcome.INSTANT;
  }

  private static int feather(PlayerRef player) {
    ItemRef boots = player.equipment(EquipmentSlot.FEET);
    return boots == null ? 0 : boots.enchantmentLevel(FEATHER_FALLING);
  }

  @ConfigDescription("Hard landings with a mace in hand make the Feather Falling on your boots count for more.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times over Feather Falling counts at levels 1, 2 and 3.", impact = "Higher values soften landings more.")
    double[] weightByLevel = {1.5D, 2D, 2.5D};
    @ConfigDoc(value = "Share of fall damage one Feather Falling level takes, as vanilla counts it.", impact = "Higher values soften landings more.")
    double cutPerLevel = 0.12D;
    @ConfigDoc(value = "Largest extra share of the fall this can take.", impact = "Higher values allow near painless landings.")
    double maximumCut = 0.8D;
  }
}
