package art.arcane.adapt.content.mutation.pairs.hunter;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.adaptation.sword.KernelGrants;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Hunter leading Swords, second ability: a Lunge Strike at a creature on your blood trail lunges further. */
public final class TrailCloser extends PairAbility<TrailCloser.Config> {
  public TrailCloser(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("golden_sword"));
    requires(SwordsLungeStrike.ID, StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraBlocksByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    if (player.isSprinting() && HunterKit.level(player, SwordsLungeStrike.ID) > 0
        && HunterKit.trailed(player, combat.target())) {
      fire(player, combat.target(), null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    double surge = byLevel(getConfig().extraBlocksByLevel, use.level()) * getConfig().surgePerBlock;
    if (KernelGrants.available()) {
      SwordsLungeStrike.surge(player, surge, 0D, SwordsLungeStrike.PUSH);
      if (use.target() != null) {
        cue(use.target(), new FxCue(HunterPairCues.TRAIL_CLOSER, FxArgs.builder().number("mid", use.target().height() * 0.5D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
            (FxEmitter emitter) -> emitter.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
      }
      return Outcome.INSTANT;
    }
    SwordsLungeStrike.surge(player, surge, 0D);
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Lunge Strike at a creature on your blood trail lunges further.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra lunge at levels 1, 2 and 3, in blocks.", impact = "Higher values close more of the gap.")
    double[] extraBlocksByLevel = {2D, 3D, 5D};
    @ConfigDoc(value = "Push given per block of extra lunge.", impact = "Higher values throw you further per block.")
    double surgePerBlock = 0.3D;

    public Config() {
      cooldownMillisByLevel = new long[]{2_000L, 2_000L, 2_000L};
    }
  }
}
