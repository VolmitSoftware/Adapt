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
import art.arcane.adapt.content.adaptation.sword.FidelityKit;
import art.arcane.adapt.content.adaptation.sword.upgraded.TempestFlow;
import art.arcane.adapt.content.mutation.pairs.Momentum;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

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

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !TargetRules.harmable(this, attacker, combat.target())) {
      return;
    }
    double forward = Momentum.approach(attacker, combat.target().location().position().subtract(attacker.location().position()),
        getConfig().startSpeed, getConfig().topSpeed);
    double fall = 0D;
    if (attacker.fallDistance() >= getConfig().minFallBlocks
        && (SwordsKit.level(attacker, KineticsMoonJump.ID) > 0 || SwordsKit.level(attacker, KineticsTerminalToggle.ID) > 0)
        && slashes.released(e, attacker)) {
      fall = attacker.fallDistance() * getConfig().damagePerBlock;
    }
    double cap = byLevel(getConfig().maxBonusByLevel, combat.level());
    if (combat.target() instanceof PlayerRef) {
      cap = Math.min(cap, getConfig().playerCap);
    }
    double bonus = Math.min(cap, Math.max(fall, forward * cap));
    if (bonus > 0D) {
      fire(attacker, combat.target(), combat.target().location(), false, new Cut(e, bonus));
    }
  }

  private record Cut(EntityDamageByEntityEvent event, double bonus) {
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    slashes.forget(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Cut cut = context(Cut.class);
    if (cut == null || cut.event().isCancelled()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    cut.event().setDamage(cut.event().damage() + cut.bonus());
    if (!FidelityKit.shock(use.center(), Math.max(1D, SwordsKit.cycloneRadius(player)), 1D, 8, player)) {
      fx(use.center(), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .burst(Particles.CRIT, 14, 0.5D)
          .sound(Sounds.BLOCK_STONE_BREAK, 0.8F, 0.6F);
    }
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword hits carry your approach speed. A falling crimson slash uses the stronger of the run and the drop.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most extra damage from speed or the fall at levels 1, 2 and 3.", impact = "Higher values reward longer drops more.")
    double[] maxBonusByLevel = {3D, 5D, 8D};
    @ConfigDoc(value = "Extra damage per block fallen.", impact = "Higher values reach the cap with shorter drops.")
    double damagePerBlock = 1D;
    @ConfigDoc(value = "Shortest fall in blocks that counts.", impact = "Higher values ignore small hops.")
    double minFallBlocks = 1.5D;
    @ConfigDoc(value = "Approach speed in blocks per second where the sword starts gaining damage.", impact = "Lower values reward slower approaches.")
    double startSpeed = 4.4D;
    @ConfigDoc(value = "Approach speed in blocks per second giving the full bonus.", impact = "Lower values reach full damage sooner.")
    double topSpeed = 8D;
    @ConfigDoc(value = "Maximum extra damage against another player.", impact = "Higher values make closing on players more dangerous.")
    double playerCap = 3D;
  }
}
