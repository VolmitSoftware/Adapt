package art.arcane.adapt.content.mutation.pairs.agility;

import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.agility.upgraded.Untouchable;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Agility leading Trag'Oul, third ability: a fall too long for Untouchable's roll is still rolled on bones from your
 * inventory, one bone taking part of the fall off, as Marrow Armor spends them.
 */
public final class BoneRoll extends PairAbility<BoneRoll.Config> {
  private static final Id CUE = Id.adapt("agility/bone_roll");
  private static final Id BONE = Id.minecraft("bone");

  public BoneRoll(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
    requires(Untouchable.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().absorbedByLevel, level), 0), 1);
  }

  /** Runs after Untouchable's HIGHEST roll, on the falls it left alone. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && e.damage() > 0D
        && AgilityMoves.rollHeld(player) && getActiveLevel(player) > 0
        && AgilityMoves.level(AgilityMoves.untouchable(), player) > 0 && player.inventory().contains(BONE, 1)) {
      fire(player, null, player.location(), false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageEvent e = context(EntityDamageEvent.class);
    PlayerRef player = use.player();
    if (e == null || e.isCancelled() || player.inventory().removeItem(BONE, 1) < 1) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D - byLevel(getConfig().absorbedByLevel, use.level())));
    cue(player.location(), new FxCue(CUE, FxArgs.builder().id("ability", getId()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.WHITE_ASH, 10, 0.4D)
        .sound(Sounds.BLOCK_BONE_BLOCK_BREAK, 0.8F, 1F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A fall too long to roll is rolled on a bone from your inventory, taking part of it off.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the fall a bone takes off at levels 1, 2 and 3.", impact = "Higher values make long falls safer.")
    double[] absorbedByLevel = {0.1D, 0.2D, 0.3D};
  }
}
