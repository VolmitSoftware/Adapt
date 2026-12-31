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
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeShieldSplitter;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.sword.SwordsLungeStrike;
import art.arcane.adapt.content.item.ItemVariants;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SwordsDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * Swords leading Axes, first ability: a sprinting Lunge Strike hit breaks the target's guard as an axe would. A shield
 * is disabled, the armor splits at full Sundering shred, a mob staggers, and your Riposte Window opens.
 */
public final class Guardbreaker extends PairAbility<Guardbreaker.Config> {
  private static final Id SLOWNESS = Id.minecraft("slowness");

  public Guardbreaker(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
    requires(SwordsLungeStrike.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().shieldDisableMillisByLevel, level), 1), 1);
    statLore(v, Format.duration(cooldownMillis(level), 1), 2);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !SwordsKit.lunging(attacker) || !canDamageTarget(attacker, combat.target())) {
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
    int level = use.level();
    Config config = getConfig();
    boolean shield = splitShield(player, target, (int) Math.max(1L, byLevel(config.shieldDisableMillisByLevel, level) / 50L));
    SunderingCleave cleave = PairAbility.owned(SunderingCleave.ID, SunderingCleave.class);
    boolean shredded = cleave != null && cleave.applyStacks(player, target, config.shredStacks, config.shredTicks);
    boolean staggered = false;
    if (!(target instanceof PlayerRef)) {
      target.addEffect(EffectInstance.of(SLOWNESS, config.staggerTicks, config.staggerAmplifier).withParticles(false));
      staggered = true;
    }
    boolean armed = SwordsKit.armRiposte(player, config.riposteMillis);
    if (!shield && !shredded && !staggered && !armed) {
      return Outcome.MISSED;
    }
    HudStatus.cooldown(player, this, cooldownMillis(level));
    Loc impact = target.location().add(0D, target.height() * 0.6D, 0D);
    cue(impact, new FxCue(SwordsDeclarations.CUE_GUARDBREAKER, FxArgs.builder().vector("direction", player.location().direction())
            .flag("shield", shield).flag("shred", shredded).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .burst(Particles.CRIT, 8, 0.3D)
            .particle(Particles.dust(SkillMaterial.SWORDS_STEEL, 0.6F), 4, 0.2D, 0.2D, 0.2D, 0.05D, 0D)
            .sound(shield ? Sounds.ITEM_SHIELD_BREAK : Sounds.ITEM_AXE_STRIP, 0.8F, 1.1F)
            .sound(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 0.6F, 1.0F));
    return Outcome.QUIET;
  }

  /** Disables a raised shield through Shield Splitter, and shows the shield flashing on a player's. */
  private boolean splitShield(PlayerRef player, LivingRef target, int ticks) {
    if (!AxeShieldSplitter.disable(player, target, ticks)) {
      return false;
    }
    if (target instanceof PlayerRef blocker) {
      AdaptApi.scheduler().runEntity(blocker, () -> {
        if (blocker.isOnline() && !blocker.isDead()) {
          ItemVariants.flashShield(blocker, ItemVariants.GUARDBREAKER, ticks);
        }
      }, 1L);
    }
    return true;
  }

  @ConfigDescription("A sprinting Lunge Strike hit breaks the guard: shield disabled, armor shredded, mobs staggered, riposte armed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long a split shield stays disabled at levels 1, 2 and 3, in milliseconds.", impact = "Higher values keep the guard down longer.")
    long[] shieldDisableMillisByLevel = {4_000L, 5_000L, 6_000L};
    @ConfigDoc(value = "Shred stacks the hit asks for; Sundering Cleave caps it at its own level's most.", impact = "Higher values always reach the cap; lower values leave stacks for later hits.")
    int shredStacks = 5;
    @ConfigDoc(value = "How long the shred lasts, in ticks.", impact = "Higher values keep the armor split longer.")
    long shredTicks = 120L;
    @ConfigDoc(value = "How long a staggered mob is slowed, in ticks.", impact = "Higher values hold mobs in place longer.")
    int staggerTicks = 20;
    @ConfigDoc(value = "Slowness amplifier of the stagger; 2 is Slowness III.", impact = "Higher values slow staggered mobs more.")
    int staggerAmplifier = 2;
    @ConfigDoc(value = "How long the Riposte Window stays armed after the hit, in milliseconds.", impact = "Higher values give more time for the follow-up.")
    long riposteMillis = 2_000L;

    public Config() {
      cooldownMillisByLevel = new long[]{10_000L, 8_000L, 6_000L};
    }
  }
}
