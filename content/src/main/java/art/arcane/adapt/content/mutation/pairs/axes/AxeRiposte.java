package art.arcane.adapt.content.mutation.pairs.axes;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Axes leading Swords, second ability: Riposte Window arms for your axe too. The first axe hit inside the window gets
 * the riposte bonus and puts Sunder stacks on the target.
 */
public final class AxeRiposte extends PairAbility<AxeRiposte.Config> {
  public AxeRiposte(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsRiposteWindow.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    SwordsRiposteWindow riposte = owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class);
    if (hit == null || riposte == null || !riposte.isEnabled()
        || riposte.riposteUntil.getOrDefault(hit.attacker().uuid(), 0L) < System.currentTimeMillis()) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    LivingRef target = use.target();
    SwordsRiposteWindow riposte = owned(SwordsRiposteWindow.ID, SwordsRiposteWindow.class);
    if (e == null || target == null || riposte == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    riposte.riposteUntil.remove(player.uuid());
    e.setDamage(e.damage() * (1D + riposte.getDamageBonus(Math.max(1, AxesKit.level(player, riposte)))));
    SunderingCleave cleave = AxesKit.sunderingCleave(player);
    if (cleave != null) {
      for (int i = 0; i < byLevel(getConfig().stacksByLevel, use.level()); i++) {
        cleave.shred(player, target);
      }
    }
    AxesKit.cue(this, player, AxesDeclarations.CUE_RIPOSTE_GLINT, FxArgs.EMPTY, FxPriority.COMBAT, player,
        () -> fx(player.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
            .particle(Particles.SWEEP_ATTACK, 2, 0D, 0D, 0D, 0.1D, 0.02D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 0.7F, 1.4F, Sounds.ITEM_SHIELD_BREAK, 0.4F, 1.2F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Riposte Window arms for your axe; the riposte hit also puts Sunder stacks on the target.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks the riposte puts on at levels 1, 2 and 3.", impact = "Higher values crack armor faster.")
    int[] stacksByLevel = {1, 2, 3};
  }
}
