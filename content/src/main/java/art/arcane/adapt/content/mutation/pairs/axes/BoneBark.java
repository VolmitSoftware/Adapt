package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeBarkHide;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Trag'Oul, third ability: with no bones to pay Marrow Armor, a heavy hit spends a Bark Hide stack
 * instead, and the bark takes part of the hit.
 */
public final class BoneBark extends PairAbility<BoneBark.Config> {
  private static final Id BONE = Id.minecraft("bone");

  public BoneBark(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_block"));
    requires(AxeBarkHide.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().absorbByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || e.damage() < getConfig().heavyHit || getActiveLevel(player) <= 0
        || player.inventory().contains(BONE, 1) || AxesKit.barkStacks(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null || AxesKit.spendBark(player, 1) <= 0) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().absorbByLevel, use.level())));
    AxesKit.cue(this, player.location().add(0D, 1D, 0D), AxesDeclarations.CUE_BONE_BARK, FxArgs.EMPTY, FxPriority.COMBAT,
        player, () -> fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .burst(Particles.CRIT, 8, 0.4D)
            .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 0.9F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("With no bones for Marrow Armor, a heavy hit spends a Bark Hide stack and the bark takes part of it.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the hit the spent bark takes at levels 1, 2 and 3.", impact = "Higher values blunt heavy hits more.")
    double[] absorbByLevel = {0.3D, 0.4D, 0.5D};
    @ConfigDoc(value = "Damage a hit must reach to count as heavy.", impact = "Lower values spend bark on smaller hits.")
    double heavyHit = 6D;
  }
}
