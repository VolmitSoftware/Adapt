package art.arcane.adapt.content.mutation.pairs.hunter;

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
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterInvis;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.BloodFrenzy;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Hunter leading Stealth, third ability: Blood Frenzy's regeneration after a hit is one level stronger and lasts
 * longer while you sneak, are invisible or veiled, or stand inside a smoke cloud.
 */
public final class ShadowMend extends PairAbility<ShadowMend.Config> {
  private final Set<UUID> healing = ConcurrentHashMap.newKeySet();
  private final Set<UUID> concealed = ConcurrentHashMap.newKeySet();

  public ShadowMend(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("gray_dye"));
    requires(BloodFrenzy.ID);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().lengthByLevel, level), 2) + "x", 1);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void before(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null) {
      return;
    }
    if (player.hasEffect(HunterKit.REGENERATION)) {
      healing.add(player.uuid());
    }
    if (hidden(player)) {
      concealed.add(player.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    PlayerRef player = HunterKit.struck(this, e);
    if (player == null) {
      return;
    }
    boolean wasHidden = concealed.remove(player.uuid());
    if (healing.remove(player.uuid()) || !wasHidden) {
      return;
    }
    if (HunterKit.reacts(player, BloodFrenzy.ID) && player.hasEffect(HunterKit.REGENERATION)) {
      fire(player, null, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    if (!HunterKit.boost(player, HunterKit.REGENERATION, 1, byLevel(getConfig().lengthByLevel, use.level()), 0)) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0D, 1D, 0D), FxCue.of(HunterPairCues.SHADOW_MEND), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.only(player).burst(Particles.HEART, 1, 0.08D));
    return Outcome.INSTANT;
  }

  private static boolean hidden(PlayerRef player) {
    return player.isSneaking() || player.isInvisible() || player.hasEffect(HunterInvis.cloak())
        || player.hasEffect(HunterKit.INVISIBILITY) || SmokeFlight.inCloud(player.location());
  }

  @ConfigDescription("Blood Frenzy's regeneration is one level stronger and longer while you sneak, are invisible or are in smoke.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How many times as long the regeneration lasts at levels 1, 2 and 3.", impact = "Higher values heal longer while hidden.")
    double[] lengthByLevel = {1.25D, 1.5D, 2D};
  }
}
