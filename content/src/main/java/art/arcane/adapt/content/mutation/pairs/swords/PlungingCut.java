package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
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
import art.arcane.adapt.content.adaptation.kinetics.KineticsMoonJump;
import art.arcane.adapt.content.adaptation.kinetics.KineticsTerminalToggle;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.content.adaptation.sword.FidelityKit;

/**
 * Swords leading Kinetics, first ability: a Crimson Cyclone slash at the end of a Moon Jump or a Terminal Toggle dive
 * adds the distance you fell to its damage, as a mace smash does.
 */
public final class PlungingCut extends PairAbility<PlungingCut.Config> {
  private final LungeHelpers.SlashClock slashes = new LungeHelpers.SlashClock();

  public PlungingCut(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("pointed_dripstone"));
    requires(TempestFlow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().maxBonusByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0
        || attacker.fallDistance() < getConfig().minFallBlocks) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || (SwordsKit.level(attacker, KineticsMoonJump.ID) <= 0
        && SwordsKit.level(attacker, KineticsTerminalToggle.ID) <= 0) || !slashes.released(e, attacker)) {
      return;
    }
    fire(attacker, combat.target(), combat.target().location(), false, e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slashes.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double bonus = Math.min(byLevel(getConfig().maxBonusByLevel, use.level()), player.fallDistance() * getConfig().damagePerBlock);
    if (bonus <= 0D) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() + bonus);
    if (!FidelityKit.shock(use.center(), Math.max(1D, SwordsKit.cycloneRadius(player)), 1D, 8, player)) {
      fx(use.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .burst(Particles.CRIT, 14, 0.5D)
          .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.6F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("A crimson slash after a Moon Jump or dive adds your fall to its damage.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra damage from the fall at levels 1, 2 and 3.", impact = "Higher values reward longer drops more.")
    double[] maxBonusByLevel = {3D, 5D, 8D};
    @ConfigDoc(value = "Extra damage per block fallen.", impact = "Higher values reach the cap with shorter drops.")
    double damagePerBlock = 1D;
    @ConfigDoc(value = "Shortest fall in blocks that counts.", impact = "Higher values ignore small hops.")
    double minFallBlocks = 1.5D;
  }
}
