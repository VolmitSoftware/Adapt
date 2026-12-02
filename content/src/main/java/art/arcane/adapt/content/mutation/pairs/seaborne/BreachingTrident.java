package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;

/** Seaborne leading Axes, first ability: a thrown trident strips armor as Sunder does and keeps a shield down. */
public final class BreachingTrident extends PairAbility<BreachingTrident.Config> {
  private static final Id SHIELD = Id.minecraft("shield");

  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("seaborne-breaching-trident"), this::shredFx,
      (PlayerRef ignored) -> {
      });

  public BreachingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.f(getConfig().armorPerStack, 1), 2);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50L, 1), 3);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = SeaborneKit.thrower(e.damager());
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0
        || !canDamageTarget(player, target)) {
      return;
    }
    fire(player, target, target.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    marks.apply(player, target, byLevel(getConfig().stacksByLevel, level), getConfig().armorPerStack,
        getConfig().toughnessRatio, getConfig().durationTicks);
    SeaborneKit.layer(target, SeaborneDeclarations.Layers.SUNDER_CRACK, byLevel(getConfig().stacksByLevel, level),
        getConfig().durationTicks);
    if (target instanceof PlayerRef blocker && blocker.isBlocking()) {
      int ticks = byLevel(getConfig().shieldTicksByLevel, level);
      blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
      fx(target.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 1.1F);
    }
    return Outcome.INSTANT;
  }

  private void shredFx(LivingRef target) {
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(SeaborneDeclarations.Cues.SUNDER_SHRED, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.FUNCTIONAL, null, (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.25D, 0.05D)
        .particle(Particles.BUBBLE, 6, 0D, 0D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ITEM_SHIELD_BREAK, 0.4F, 1.4F));
  }

  @Override
  public void unregister() {
    marks.clear();
    super.unregister();
  }

  @ConfigDescription("Thrown trident hits strip armor in Sunder stacks and keep a raised shield down.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Most Sunder stacks thrown tridents build on one target at levels 1, 2 and 3.", impact = "Higher values strip more armor from a target you keep hitting.")
    int[] stacksByLevel = {1, 2, 3};
    @ConfigDoc(value = "Armor points each stack takes away.", impact = "Higher values make each stack strip more armor.")
    double armorPerStack = 2D;
    @ConfigDoc(value = "Armor toughness taken per stack, as a share of the armor taken.", impact = "Higher values also strip more toughness.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the stripped armor stays off after the last hit.", impact = "Higher values keep targets exposed longer.")
    int durationTicks = 120;
    @ConfigDoc(value = "Ticks a struck player's raised shield stays disabled at levels 1, 2 and 3.", impact = "Higher values keep shields down longer.")
    int[] shieldTicksByLevel = {20, 40, 60};
  }
}
