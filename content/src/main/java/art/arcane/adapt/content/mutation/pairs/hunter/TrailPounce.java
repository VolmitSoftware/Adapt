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
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterPairCues;
import art.arcane.adapt.content.adaptation.hunter.upgraded.StalkersTrail;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Hunter leading Unarmed, second ability: a sprinting punch on a mob on your blood trail lands harder and keeps the trail going. */
public final class TrailPounce extends PairAbility<TrailPounce.Config> {
  public TrailPounce(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("rabbit_hide"));
    requires(StalkersTrail.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack != null && attack.attacker().isSprinting() && !ItemKinds.isMelee(attack.mainHand())
        && attack.target() instanceof LivingRef target && HunterKit.trailed(attack.attacker(), target)) {
      fire(attack.attacker(), target, null, false, e);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    PlayerRef player = use.player();
    StalkersTrail stalkers = HunterKit.stalkers(player);
    if (e == null || use.target() == null || stalkers == null) {
      return Outcome.MISSED;
    }
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, use.level())));
    stalkers.refresh(player, use.target());
    cue(use.target().location().add(0D, use.target().height() * 0.5D, 0D), new FxCue(HunterPairCues.TRAIL_POUNCE, FxArgs.builder()
        .vector("direction", use.target().location().position().subtract(player.location().position()))
        .number("ground", 0.05D - use.target().height() * 0.5D).build()), FxPriority.COMBAT, FxKind.AESTHETIC, use.player(),
        (FxEmitter emitter) -> {
        });
    return Outcome.INSTANT;
  }

  @ConfigDescription("A sprinting punch on a trailed mob lands harder and starts its trail over.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra punch damage at levels 1, 2 and 3. 0.2 is 20%.", impact = "Higher values make the pounce hit harder.")
    double[] bonusByLevel = {0.3D, 0.45D, 0.6D};
  }
}
