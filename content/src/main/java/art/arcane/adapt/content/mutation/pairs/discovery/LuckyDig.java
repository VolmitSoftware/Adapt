package art.arcane.adapt.content.mutation.pairs.discovery;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.discovery.DiscoveryArchaeologist;
import art.arcane.adapt.content.adaptation.hunter.HunterLuck;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.DiscoveryDeclarations;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.block.BlockBrushEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.concurrent.ThreadLocalRandom;

/** Discovery leading Hunter, third ability: while Hunter's Luck is on you, Archaeologist's rare finds come up more often. */
public final class LuckyDig extends PairAbility<LuckyDig.Config> {
  public LuckyDig(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("brush"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(multiplier(level), 1) + "x", 1);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(BlockBrushEvent e) {
    PlayerRef player = e.player();
    if (!PairFinds.finishesBrush(e) || getActiveLevel(player) <= 0 || !lucky(player)) {
      return;
    }
    BlockRef block = e.block();
    fire(player, null, block.center(), Mutations.farmed(block));
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double extra = PairFinds.rareChance(player, getConfig().rareChanceWithoutArchaeologist) * (multiplier(use.level()) - 1D);
    if (ThreadLocalRandom.current().nextDouble() >= extra) {
      return Outcome.MISSED;
    }
    PairFinds.give(player, DiscoveryArchaeologist.rollReward(true), use.center());
    cue(use.center(), FxCue.of(DiscoveryDeclarations.CUE_CLOVER_GLINT), FxPriority.GAMEPLAY, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WAX_ON, 10, 0.4D));
    return Outcome.INSTANT;
  }

  /** Whether Hunter's Luck's luck is on the player now. */
  static boolean lucky(PlayerRef player) {
    HunterLuck luck = PairAbility.owned(HunterLuck.ID, HunterLuck.class);
    Long until = luck == null ? null : luck.luckUntil.get(player.uuid());
    return until != null && until > System.currentTimeMillis();
  }

  double multiplier(int level) {
    return Math.max(1D, byLevel(getConfig().multiplierByLevel, level));
  }

  @ConfigDescription("While Hunter's Luck is on you, Archaeologist's rare finds come up more often.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Rare find chance multiplier at levels 1, 2 and 3.", impact = "Higher values turn up more rare finds.")
    double[] multiplierByLevel = {1.5D, 2D, 3D};
    @ConfigDoc(value = "Rare find chance used when you have not learned Archaeologist.", impact = "Higher values make the extra find likelier.")
    double rareChanceWithoutArchaeologist = 0.04D;
  }
}
