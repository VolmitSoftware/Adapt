package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.nether.NetherGhastWard;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;

/**
 * Axes leading Nether, third ability: while you carry Bark Hide stacks, burning no longer eats your bark absorption,
 * and fireballs and blasts are cut harder than Ghast Ward alone would.
 */
public final class CharredBark extends PairAbility<CharredBark.Config> {
  private static final Rgb CHARRED = new Rgb(40, 28, 22);
  public CharredBark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("charcoal"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, "x" + Format.f(byLevel(getConfig().wardMultiplierByLevel, level), 2), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() <= 0D || getActiveLevel(player) <= 0
        || AxesKit.barkStacks(player) <= 0 || (!burning(e) && !blast(e))) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null) {
      return Outcome.MISSED;
    }
    if (burning(e)) {
      int plates = AxesKit.barkStacks(player);
      LayerPort layers = LayerPort.current();
      if (plates > 0 && layers.available()) {
        layers.show(player, LayerSpec.of(AxesDeclarations.LAYER_BARK).value(plates).tint(CHARRED).forTicks(40));
        AxesKit.cue(this, player, AxesDeclarations.CUE_CHARRED_BARK, FxArgs.EMPTY, FxPriority.AMBIENT, player, () -> {
        });
      }
      double hurt = e.finalDamage();
      if (player.absorption() <= 0D || player.health() - hurt <= 0D) {
        return Outcome.MISSED;
      }
      e.setCancelled(true);
      player.setHealth(player.health() - hurt);
      return Outcome.MISSED;
    }
    NetherGhastWard ward = owned(NetherGhastWard.ID, NetherGhastWard.class);
    int wardLevel = Math.max(1, AxesKit.level(player, ward));
    double cut = ward == null || !ward.isEnabled() ? getConfig().baseCut
        : e instanceof EntityDamageByEntityEvent ? ward.getGhastProjectileReduction(wardLevel) : ward.getExplosionReduction(wardLevel);
    double share = Math.min(getConfig().maxCut, cut * byLevel(getConfig().wardMultiplierByLevel, use.level()));
    e.setDamage(e.damage() * (1D - share));
    return Outcome.INSTANT;
  }

  private static boolean burning(EntityDamageEvent e) {
    return e.cause() == DamageCause.FIRE_TICK || e.cause() == DamageCause.FIRE;
  }

  private static boolean blast(EntityDamageEvent e) {
    return e.cause() == DamageCause.BLOCK_EXPLOSION || e.cause() == DamageCause.ENTITY_EXPLOSION
        || (e instanceof EntityDamageByEntityEvent hit && hit.damager() != null && hit.damager().has(EntityTrait.FIREBALL));
  }

  @ConfigDescription("Burning no longer eats Bark Hide absorption, and fireballs and blasts are cut harder than Ghast Ward alone.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Multiplier on Ghast Ward's cut at levels 1, 2 and 3.", impact = "Higher values cut fireballs and blasts more.")
    double[] wardMultiplierByLevel = {1.25D, 1.5D, 1.75D};
    @ConfigDoc(value = "Cut used when Ghast Ward is not registered, as a share of the hit.", impact = "Higher values cut more.")
    double baseCut = 0.2D;
    @ConfigDoc(value = "Largest share of a fireball or blast the cut may take.", impact = "Keep below 1 so blasts still hurt.")
    double maxCut = 0.8D;
  }
}
