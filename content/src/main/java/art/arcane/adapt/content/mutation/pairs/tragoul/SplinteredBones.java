package art.arcane.adapt.content.mutation.pairs.tragoul;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.viewer.LayerSpec;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCorpseExplosion;
import art.arcane.adapt.content.adaptation.tragoul.TragoulCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.TragOulDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

/**
 * TragOul leading Axes, first ability: Corpse Explosion bursts into bone splinters that put Sunder stacks on each mob
 * it hits, and from level 2 knock down a raised shield as Shield Splitter does.
 */
public final class SplinteredBones extends PairAbility<SplinteredBones.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private static final int SPLINTER_TICKS = 40;
  private final AxeSunderMarks sunder = new AxeSunderMarks(this, Id.adapt("tragoul-splintered-bones"),
      (LivingRef target) -> {
      }, (PlayerRef attacker) -> {
      });

  public SplinteredBones(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone_meal"));
    requires(TragoulCorpseExplosion.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, onOff(level >= getConfig().shieldBreakLevel), 2);
  }

  @Override
  public void unregister() {
    sunder.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef player) || getActiveLevel(player) <= 0) {
      return;
    }
    LivingRef victim = NovaBursts.novaVictim(e, player);
    if (victim != null) {
      fire(player, victim, null, false);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef victim = use.target();
    if (victim == null || victim.isDead()) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int stacks = byLevel(getConfig().stacksByLevel, use.level());
    for (int stack = 0; stack < stacks; stack++) {
      sunder.apply(player, victim, stacks, getConfig().armorPerStack, getConfig().toughnessRatio,
          getConfig().sunderTicks);
    }
    if (use.level() >= getConfig().shieldBreakLevel && victim instanceof PlayerRef blocker && blocker.isBlocking()) {
      AdaptApi.scheduler().runEntity(blocker, () -> blocker.setCooldown(SHIELD,
          Math.max(blocker.cooldownTicks(SHIELD), getConfig().shieldDisableTicks)));
      fx(victim.location().add(0, victim.height() * 0.6D, 0), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 0.9F);
    }
    Loc hit = victim.location().add(0, victim.height() * 0.5D, 0);
    TragoulCues.play(this, hit, TragOulDeclarations.CUE_SPLINTERS,
        TragoulCues.toward(hit, player.location().add(0, 1D, 0)).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.burst(Particles.WHITE_ASH, 8, 0.3D));
    TragoulCues.layer(victim, LayerSpec.of(TragOulDeclarations.LAYER_SPLINTERS).value(stacks)
        .forTicks(SPLINTER_TICKS));
    return Outcome.INSTANT;
  }

  @ConfigDescription("Corpse Explosion splinters give each mob hit Sunder stacks and, from level 2, knock down raised shields.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks each nova victim gets, and its stack cap, at levels 1, 2 and 3.", impact = "Higher values strip more armor.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Armor removed per Sunder stack.", impact = "Higher values strip more armor per stack.")
    double armorPerStack = 2D;
    @ConfigDoc(value = "Armor toughness removed per stack, as a share of the armor removed.", impact = "Higher values also strip toughness.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the Sunder stacks last.", impact = "Higher values keep armor open longer.")
    int sunderTicks = 100;
    @ConfigDoc(value = "Lowest level at which the splinters knock down raised shields.", impact = "Lower values break shields sooner.")
    int shieldBreakLevel = 2;
    @ConfigDoc(value = "Ticks a knocked down shield cannot be raised.", impact = "Higher values keep shields down longer.")
    int shieldDisableTicks = 100;
  }
}
