package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.viewer.LayerLook;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedStrike;
import art.arcane.adapt.content.adaptation.unarmed.upgraded.TitanFists;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Unarmed, third ability: while Armor-Up plating is on you from a sprint, Titan Fists' Glass Cannon
 * counts your worn armor for less, so you can run in armored and still hit nearly as if bare.
 */
public final class LightPlating extends PairAbility<LightPlating.Config> {
  private static final Id CUE_FISTS = Id.adapt("agility/light_plating");
  private static final Id LAYER_FISTS = LayerLook.declare(Id.adapt("agility/fist_plates"), LayerLook.tint(Id.minecraft("iron_block"), 0xCCE0E0E0));
  public LightPlating(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_chestplate"));
    requires(TitanFists.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().ignoredByLevel, level), 0), 1);
  }

  /** Runs after Titan Fists' NORMAL handler, adding what the lighter armor reading gives back. */
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.damager() instanceof PlayerRef player && !ItemKinds.isTool(player.inventory().mainHand())
        && !ItemKinds.isTool(player.inventory().offHand()) && getActiveLevel(player) > 0
        && AgilityMoves.armorUpArmor(player) > 0D && getArmorValue(player) > 0D) {
      fire(player, e.entity(), e.entity().location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    TitanFists titan = PairAbility.owned(TitanFists.ID, TitanFists.class);
    PlayerRef player = use.player();
    int titanLevel = AgilityMoves.level(titan, player);
    if (e == null || titanLevel <= 0) {
      return Outcome.MISSED;
    }
    double fist = UnarmedStrike.fist(e, player);
    double armor = getArmorValue(player);
    double lighter = armor * (1D - byLevel(getConfig().ignoredByLevel, use.level()));
    double gained = titan.damage(fist, lighter, titanLevel) - titan.damage(fist, armor, titanLevel);
    if (gained <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + gained);
    if (LayerPort.current().available()) {
      LayerPort.current().show(player, LayerSpec.of(LAYER_FISTS).forTicks(10));
    }
    cue(e.entity().location(), AgilityMoves.cue(CUE_FISTS, this), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 4, 0.3D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With Armor-Up plating on, Glass Cannon counts your worn armor for less.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of your worn armor Glass Cannon ignores while plated at levels 1, 2 and 3.", impact = "Higher values hit closer to bare-handed.")
    double[] ignoredByLevel = {0.4D, 0.7D, 1D};
  }
}
