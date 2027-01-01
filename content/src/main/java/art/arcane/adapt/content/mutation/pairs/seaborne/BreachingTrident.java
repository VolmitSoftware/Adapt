package art.arcane.adapt.content.mutation.pairs.seaborne;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.LayerPort;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.axe.AxeSwings;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.SeaborneDeclarations;
import art.arcane.adapt.content.skill.SkillAxes;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Seaborne leading Axes, first ability: thrown trident hits lay Sunder stacks and keep a raised shield down, and the
 * next axe hit on that target spends the stacks for extra damage and launches the target with a Heavy Blow.
 */
public final class BreachingTrident extends PairAbility<BreachingTrident.Config> {
  private static final Id SHIELD = Id.minecraft("shield");
  private static volatile @Nullable BreachingTrident active;

  /** The stacks a player's thrown tridents laid on a target, kept so only that player's axe cashes them in. */
  private record Laid(UUID player, LivingRef target) {
  }

  /** What an axe hit took off a target: the stacks spent and the damage they add. */
  public record Spent(int stacks, double bonus) {
    static final Spent NONE = new Spent(0, 0D);
  }

  private final Map<UUID, Laid> laid = new ConcurrentHashMap<>();
  private final AxeSunderMarks marks = new AxeSunderMarks(this, Id.adapt("seaborne-breaching-trident"), this::shredFx,
      (PlayerRef ignored) -> {
      });

  public BreachingTrident(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("chainmail_chestplate"));
    active = this;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, byLevel(getConfig().stacksByLevel, level), 1);
    statLore(v, Format.f(getConfig().armorPerStack, 1), 2);
    statLore(v, Format.duration(byLevel(getConfig().shieldTicksByLevel, level) * 50L, 1), 3);
    statLore(v, Format.f(byLevel(getConfig().consumeDamageByLevel, level), 1), 4);
  }

  /** The player's stacks on {@code target} and the damage they add, taken off the target; none unless the player's own tridents laid them. */
  public static Spent spend(PlayerRef player, LivingRef target) {
    BreachingTrident ability = active;
    return ability == null ? Spent.NONE : ability.take(player, target);
  }

  private Spent take(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    Laid mine = laid.get(target.uuid());
    if (level <= 0 || mine == null || !mine.player().equals(player.uuid())) {
      return Spent.NONE;
    }
    int stacks = marks.stacks(target);
    laid.remove(target.uuid());
    if (stacks <= 0) {
      return Spent.NONE;
    }
    marks.reset(target);
    LayerPort.current().hide(target, SeaborneDeclarations.Layers.SUNDER_CRACK);
    double bonus = stacks * byLevel(getConfig().consumeDamageByLevel, level);
    burstFx(target, stacks, player);
    return new Spent(stacks, bonus);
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

  /** An axe swing on a target the player's tridents cracked spends the stacks for extra damage. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void swung(EntityDamageByEntityEvent e) {
    if (!AxeSwings.primary(e) || !(e.damager() instanceof PlayerRef player) || !(e.entity() instanceof LivingRef target)
        || getActiveLevel(player) <= 0 || !canDamageTarget(player, target)) {
      return;
    }
    Spent spent = take(player, target);
    if (spent.stacks() <= 0) {
      return;
    }
    e.setDamage(e.damage() + spent.bonus());
    if (spent.stacks() >= Math.max(1, getConfig().launchStacks)) {
      AdaptApi.content().skill(SkillAxes.ID).filter(SkillAxes.class::isInstance).map(SkillAxes.class::cast)
          .ifPresent((SkillAxes axes) -> axes.landHeavyBlow(player, target));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    laid.values().removeIf((Laid mine) -> mine.player().equals(e.player().uuid()));
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef target = use.target();
    if (target == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int level = use.level();
    int cap = byLevel(getConfig().stacksByLevel, level);
    pruneLaid();
    marks.apply(player, target, cap, getConfig().armorPerStack, getConfig().toughnessRatio, getConfig().durationTicks,
        getConfig().stacksPerHit);
    int held = marks.stacks(target);
    if (held > 0) {
      laid.put(target.uuid(), new Laid(player.uuid(), target));
    }
    SeaborneKit.layer(target, SeaborneDeclarations.Layers.SUNDER_CRACK, held, getConfig().durationTicks);
    if (target instanceof PlayerRef blocker && blocker.isBlocking()) {
      int ticks = byLevel(getConfig().shieldTicksByLevel, level);
      blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
      fx(target.location().add(0D, 1D, 0D), FxPriority.COMBAT, FxKind.AESTHETIC, player)
          .sound(Sounds.ITEM_SHIELD_BREAK, 0.8F, 1.1F);
    }
    return Outcome.INSTANT;
  }

  private void pruneLaid() {
    if (laid.size() > getConfig().maxTracked) {
      laid.values().removeIf((Laid mine) -> !mine.target().isValid() || mine.target().isDead() || marks.stacks(mine.target()) <= 0);
    }
  }

  private void shredFx(LivingRef target) {
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(SeaborneDeclarations.Cues.SUNDER_SHRED, FxArgs.EMPTY), FxPriority.COMBAT, FxKind.FUNCTIONAL, null, (FxEmitter fallback) -> fallback
        .particle(Particles.CRIT, 6, 0D, 0D, 0D, 0.25D, 0.05D)
        .particle(Particles.BUBBLE, 6, 0D, 0D, 0D, 0.3D, 0.05D)
        .sound(Sounds.ITEM_SHIELD_BREAK, 0.4F, 1.4F));
  }

  private void burstFx(LivingRef target, int stacks, PlayerRef player) {
    FxArgs args = FxArgs.builder().integer("stacks", stacks).build();
    cue(target.location().add(0D, target.height() * 0.6D, 0D), new FxCue(SeaborneDeclarations.Cues.BREACH_BURST, args),
        FxPriority.COMBAT, FxKind.FUNCTIONAL, player, (FxEmitter fallback) -> fallback
            .particle(Particles.CRIT, 8 + stacks * 3, 0D, 0D, 0D, 0.35D, 0.1D)
            .sound(Sounds.BLOCK_ANVIL_LAND, 0.5F, 1.5F));
  }

  @Override
  public void unregister() {
    marks.clear();
    laid.clear();
    if (active == this) {
      active = null;
    }
    super.unregister();
  }

  @ConfigDescription("Thrown trident hits strip armor in Sunder stacks and keep a raised shield down, and your next axe hit on that target spends the stacks for extra damage and a Heavy Blow.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Sunder stacks one thrown trident hit lays.", impact = "Higher values strip armor in fewer throws.")
    int stacksPerHit = 2;
    @ConfigDoc(value = "Sunder stacks an axe must spend to launch the target with a Heavy Blow.", impact = "Higher values require more throws before the axe can launch.")
    int launchStacks = 2;
    @ConfigDoc(value = "Most Sunder stacks thrown tridents build on one target at levels 1, 2 and 3.", impact = "Higher values strip more armor from a target you keep hitting.")
    int[] stacksByLevel = {2, 3, 4};
    @ConfigDoc(value = "Armor points each stack takes away.", impact = "Higher values make each stack strip more armor.")
    double armorPerStack = 2D;
    @ConfigDoc(value = "Armor toughness taken per stack, as a share of the armor taken.", impact = "Higher values also strip more toughness.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks the stripped armor stays off after the last hit.", impact = "Higher values keep targets exposed longer and give the axe more time to follow.")
    int durationTicks = 160;
    @ConfigDoc(value = "Ticks a struck player's raised shield stays disabled at levels 1, 2 and 3.", impact = "Higher values keep shields down longer.")
    int[] shieldTicksByLevel = {40, 60, 80};
    @ConfigDoc(value = "Extra damage each stack adds to your next axe hit on the target, at levels 1, 2 and 3.", impact = "Higher values make the axe follow-up hit harder.")
    double[] consumeDamageByLevel = {2D, 2.5D, 3D};
    @ConfigDoc(value = "Targets tracked before stale stack records are pruned.", impact = "Higher values keep more stack records in memory.")
    int maxTracked = 256;
  }
}
