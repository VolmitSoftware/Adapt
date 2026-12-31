package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.hunter.HunterBloodTrail;
import art.arcane.adapt.content.adaptation.hunter.HunterWounds;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCurseOfFrailty;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * TragOul leading Hunter, third ability: a mob that Curse of Frailty weakens for hitting you starts bleeding a Blood
 * Trail at once, whatever health it has left.
 */
public final class MarkedAttacker extends PairAbility<MarkedAttacker.Config> {
  private static final int MAX_TRACKED = 32;
  private final HunterWounds wounds = new HunterWounds(this, (PlayerRef player) -> {
  });

  public MarkedAttacker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("redstone"));
    requires(TragoulCurseOfFrailty.ID, HunterBloodTrail.ID);
    setInterval(250);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().trailTicksByLevel, level) * 50D, 0), 1);
  }

  @Override
  public boolean hasTickDemand() {
    return !wounds.isEmpty();
  }

  @Override
  public void onTick() {
    wounds.tick(MAX_TRACKED, new HunterWounds.Style(0.6D, 10));
  }

  @Override
  public void unregister() {
    wounds.clear();
    super.unregister();
  }

  @Handle
  public void on(PlayerQuitEvent e) {
    wounds.forget(e.player().uuid());
  }

  @LearnerOnly(Actor.VICTIM)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef attacker = ThornsHits.attacker(e);
    if (attacker == null || attacker instanceof PlayerRef || ThornsHits.level(player, TragoulCurseOfFrailty.ID) <= 0
        || ThornsHits.level(player, HunterBloodTrail.ID) <= 0) {
      return;
    }
    fire(player, attacker, null, false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    LivingRef attacker = use.target();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !canDamageTarget(player, attacker)) {
      return Outcome.MISSED;
    }
    int ticks = byLevel(getConfig().trailTicksByLevel, use.level());
    wounds.mark(player, attacker, ticks, getConfig().trailRange, MAX_TRACKED);
    TragoulCues.play(this, attacker, TragOulDeclarations.CUE_FRAILTY_DRIPS,
        FxArgs.builder().number("h", attacker.height() + 0.3D).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.DAMAGE_INDICATOR, 4, 0D, attacker.height() * 0.5D, 0D, 0.3D, 0D));
    return Outcome.lasting(attacker, ticks);
  }

  @ConfigDescription("A mob cursed by Curse of Frailty for hitting you is marked with your Blood Trail at once.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the trail lasts, in ticks, at levels 1, 2 and 3.", impact = "Higher values let you follow the attacker longer.")
    int[] trailTicksByLevel = {400, 700, 1200};
    @ConfigDoc(value = "Blocks within which you can see the trail.", impact = "Higher values show the trail from further off.")
    double trailRange = 32D;

    public Config() {
      cooldownMillisByLevel = new long[]{8000L, 5000L, 3000L};
    }
  }
}
