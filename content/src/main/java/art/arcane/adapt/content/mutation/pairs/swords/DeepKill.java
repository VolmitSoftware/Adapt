package art.arcane.adapt.content.mutation.pairs.swords;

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
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeHardening;
import art.arcane.adapt.content.adaptation.pickaxe.PickaxeStoneSkin;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.value.Id;

/**
 * Swords leading Pickaxe, second ability: a sword kill below sea level adds Stone Skin stacks, as stone breaks do, up
 * to the resistance tier your Stone Skin reaches.
 */
public final class DeepKill extends PairAbility<DeepKill.Config> {
  private final PickaxeHardening hardening = new PickaxeHardening(this, playerState());

  public DeepKill(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("deepslate"));
    requires(PickaxeStoneSkin.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksPerKillByLevel, level), 1);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = SwordsKit.swordKiller(e);
    if (killer == null || getActiveLevel(killer) <= 0 || SwordsKit.level(killer, PickaxeStoneSkin.ID) <= 0
        || e.entity().location().blockY() >= e.entity().world().seaLevel()) {
      return;
    }
    fire(killer, null, killer.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int tierCap = Math.min(getConfig().maxTier, SwordsKit.level(player, PickaxeStoneSkin.ID));
    if (tierCap <= 0) {
      return Outcome.MISSED;
    }
    PickaxeHardening.Step step = null;
    for (int i = 0; i < byLevel(getConfig().stacksPerKillByLevel, use.level()); i++) {
      step = hardening.harden(player, tierCap, getConfig().killsPerTier, getConfig().stackDurationMillis,
          getConfig().effectDurationTicks);
    }
    if (step == null || !step.gained()) {
      return Outcome.MISSED;
    }
    cue(player.location().add(0, 1, 0), FxCue.of(SwordsPairCues.DEEP_KILL), FxPriority.TRANSITION, FxKind.FUNCTIONAL, player,
        (FxEmitter emitter) -> emitter
        .particle(Particles.CLOUD, 6, 0.4D, 0.5D, 0.4D, 0.01D, 0D));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Sword kills below sea level add Stone Skin stacks, as stone breaks do.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Stone Skin stacks one kill adds, at levels 1, 2 and 3.", impact = "Higher values harden you faster.")
    int[] stacksPerKillByLevel = {1, 2, 3};
    @ConfigDoc(value = "Stacks per resistance tier, as Stone Skin counts stone breaks.", impact = "Lower values reach each tier sooner.")
    int killsPerTier = 4;
    @ConfigDoc(value = "How long the stacks last without a new kill, in milliseconds.", impact = "Higher values keep the stacks between fights.")
    long stackDurationMillis = 6_000L;
    @ConfigDoc(value = "How long each resistance refresh lasts, in ticks.", impact = "Higher values keep resistance longer.")
    int effectDurationTicks = 80;
    @ConfigDoc(value = "Highest resistance tier the stacks reach; your Stone Skin level caps it too.", impact = "Higher values allow stronger resistance.")
    int maxTier = 4;
  }
}
