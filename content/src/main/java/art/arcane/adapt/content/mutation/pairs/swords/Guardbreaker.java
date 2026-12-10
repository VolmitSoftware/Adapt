package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.adaptation.sword.SwordsRiposteWindow;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Swords leading Axes, first ability: a Lunge Strike into a raised shield splits it as an axe would, and your Riposte
 * Window opens at once for the follow-up.
 */
public final class Guardbreaker extends PairAbility<Guardbreaker.Config> {
  private static final Id SHIELD = Id.minecraft("shield");

  public Guardbreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().disableMillisByLevel, level), 1), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !SwordsKit.lunging(attacker) || !LungeHelpers.blocking(combat.target())) {
      return;
    }
    fire(attacker, combat.target(), combat.target().location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    boolean split = false;
    if (target instanceof PlayerRef blocker) {
      int ticks = (int) Math.max(1L, byLevel(getConfig().disableMillisByLevel, use.level()) / 50L);
      AdaptApi.scheduler().runEntity(blocker, () -> {
        if (blocker.isOnline() && !blocker.isDead()) {
          blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
          blocker.stopUsingItem();
          ItemVariants.flashShield(blocker, ItemVariants.GUARDBREAKER, ticks);
        }
      }, 1L);
      split = true;
    }
    SwordsRiposteWindow riposte = SwordsKit.riposteWindow();
    boolean armed = riposte != null
        && SwordsKit.armRiposte(player, riposte.getWindowMillis(Math.max(1, riposte.getActiveLevel(player))));
    if (!split && !armed) {
      return Outcome.MISSED;
    }
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(SwordsDeclarations.CUE_GUARDBREAKER,
        FxArgs.builder().vector("direction", player.location().direction()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .burst(Particles.CRIT, 10, 0.3D)
        .chord(Sounds.ITEM_SHIELD_BREAK, 0.8F, 1.1F, Sounds.ENTITY_PLAYER_ATTACK_SWEEP, 0.5F, 1.4F));
    return Outcome.INSTANT;
  }

  @ConfigDescription("A Lunge Strike into a raised shield disables it and arms your riposte.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a split shield stays disabled at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the guard down longer.")
    long[] disableMillisByLevel = {3_000L, 4_000L, 5_000L};

    public Config() {
      cooldownMillisByLevel = new long[]{16_000L, 12_000L, 10_000L};
    }
  }
}
