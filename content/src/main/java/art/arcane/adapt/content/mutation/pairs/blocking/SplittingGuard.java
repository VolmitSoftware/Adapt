package art.arcane.adapt.content.mutation.pairs.blocking;

import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.axe.AxeSunderMarks;
import art.arcane.adapt.content.adaptation.axe.upgraded.SunderingCleave;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.pairs.TargetRules;
import art.arcane.adapt.content.mutation.pairs.axes.AxesKit;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Blocking leading Axes, first ability: with an axe in hand, each hit the raised shield blocks splits the attacker's
 * armor by one Sundering Cleave shred stack and a parry splits it fully. The next axe hit on a fully split target
 * within a few seconds lands for bonus damage, once per window. A parry also disables a shield-holding attacker's
 * shield.
 */
public final class SplittingGuard extends ShieldAbility<SplittingGuard.Config> {
  private final AxeSunderMarks fallback = new AxeSunderMarks(this, Id.adapt("splitting-guard-sunder"),
      (LivingRef target) -> {
      }, (PlayerRef attacker) -> {
      });
  private final Map<UUID, Long> windows = playerState();

  public SplittingGuard(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("iron_axe"), Hook.BLOCK, Hook.PARRY);
  }

  @Override
  public void unregister() {
    fallback.clear();
    super.unregister();
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().bonusByLevel, level), 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().disableTicksByLevel, level) * 50D, 0), 2);
  }

  @Override
  protected void onBlocked(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ItemKinds.isAxe(defender.inventory().mainHand())) {
      fire(defender, attacker, null, false, Boolean.FALSE);
    }
  }

  @Override
  protected void onParry(PlayerRef defender, @Nullable LivingRef attacker, EntityDamageByEntityEvent hit) {
    if (attacker != null && ItemKinds.isAxe(defender.inventory().mainHand())) {
      fire(defender, attacker, null, false, Boolean.TRUE);
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    LivingRef attacker = use.target();
    PlayerRef defender = use.player();
    if (attacker == null || !attacker.isValid() || attacker.isDead() || !TargetRules.harmable(this, defender, attacker)) {
      return Outcome.MISSED;
    }
    boolean parry = Boolean.TRUE.equals(context(Boolean.class));
    int added = parry ? Integer.MAX_VALUE : getConfig().stacksPerBlock;
    int gained = split(defender, attacker, added);
    windows.put(defender.uuid(), System.currentTimeMillis());
    if (parry && attacker instanceof PlayerRef other && BlockingShields.held(this, other)) {
      int ticks = byLevel(getConfig().disableTicksByLevel, use.level());
      other.setCooldown(BlockingShields.SHIELD, Math.max(other.cooldownTicks(BlockingShields.SHIELD), ticks));
    }
    GuardFx.cue(this, attacker, BlockingDeclarations.CUE_GUARD_SPLIT, FxArgs.builder()
            .vector("direction", attacker.location().position().subtract(defender.location().position()).withY(0D))
            .integer("stacks", Math.max(1, gained)).flag("parry", parry).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, defender, (FxEmitter fx) -> fx
            .burst(GuardFx.crack(Id.minecraft("oak_planks")), 4, 0.3D)
            .burst(GuardFx.crack(Id.minecraft("iron_block")), 3, 0.3D)
            .sound(Sounds.ITEM_AXE_STRIP, 0.4F, 0.8F));
    return Outcome.INSTANT;
  }

  /** Adds up to {@code added} shred stacks, capped where Sundering Cleave caps them; the stacks gained. */
  private int split(PlayerRef defender, LivingRef attacker, int added) {
    SunderingCleave cleave = AxesKit.sunderingCleave(defender);
    if (cleave != null) {
      int cap = cleave.getMaxStacks(cleave.getActiveLevel(defender));
      int before = cleave.stacks(defender, attacker);
      cleave.shred(defender, attacker, Math.min(added, cap));
      return Math.max(0, cleave.stacks(defender, attacker) - before);
    }
    Config c = getConfig();
    return fallback.apply(defender, attacker, c.fallbackMaxStacks, c.fallbackArmorPerStack, c.toughnessRatio,
        c.fallbackStackTicks, Math.min(added, c.fallbackMaxStacks));
  }

  private boolean fullySplit(PlayerRef p, LivingRef target) {
    SunderingCleave cleave = AxesKit.sunderingCleave(p);
    if (cleave != null) {
      return cleave.stacks(p, target) >= cleave.getMaxStacks(cleave.getActiveLevel(p));
    }
    return fallback.stacks(target) >= getConfig().fallbackMaxStacks;
  }

  /** The first axe hit within the window on a fully split target lands harder, once. */
  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void felling(EntityDamageByEntityEvent e) {
    if (!(e.damager() instanceof PlayerRef p) || !(e.entity() instanceof LivingRef target) || e.isCancelled()
        || e.cause() != DamageCause.ENTITY_ATTACK || AbilityDamage.dealing()) {
      return;
    }
    Long opened = windows.get(p.uuid());
    int level = getActiveLevel(p);
    if (opened == null || level <= 0 || !usable() || !ItemKinds.isAxe(p.inventory().mainHand())) {
      return;
    }
    if (System.currentTimeMillis() - opened > getConfig().bonusWindowMillis) {
      windows.remove(p.uuid(), opened);
      return;
    }
    if (!fullySplit(p, target) || !TargetRules.harmable(this, p, target)) {
      return;
    }
    windows.remove(p.uuid(), opened);
    e.setDamage(e.damage() * (1D + byLevel(getConfig().bonusByLevel, level)));
    GuardFx.cue(this, target, BlockingDeclarations.CUE_GUARD_FELLED, FxArgs.builder()
            .vector("direction", target.location().position().subtract(p.location().position()).withY(0D)).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, p, (FxEmitter fx) -> fx
            .burst(GuardFx.crack(Id.minecraft("iron_block")), 6, 0.35D)
            .sound(Sounds.ITEM_SHIELD_BREAK, 0.7F, 0.6F));
  }

  @ConfigDescription("With an axe in hand, blocked hits split the attacker's armor, a parry splits it fully, and the next axe hit on fully split armor lands harder.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bonus damage of the axe hit on fully split armor at levels 1, 2 and 3.", impact = "Higher values make the cashing hit heavier.")
    double[] bonusByLevel = {0.3D, 0.45D, 0.6D};
    @ConfigDoc(value = "Milliseconds after a blocked hit that the bonus hit is still open.", impact = "Higher values give more time to swing.")
    long bonusWindowMillis = 3000L;
    @ConfigDoc(value = "Ticks a parried player's shield is disabled at levels 1, 2 and 3.", impact = "Higher values leave the attacker open longer.")
    int[] disableTicksByLevel = {60, 80, 100};
    @ConfigDoc(value = "Shred stacks one blocked hit adds.", impact = "Higher values split armor faster.")
    int stacksPerBlock = 1;
    @ConfigDoc(value = "Armor each stack strips when you do not hold Sundering Cleave.", impact = "Higher values strip more armor without the upgrade.")
    double fallbackArmorPerStack = 2D;
    @ConfigDoc(value = "Most stacks one attacker carries when you do not hold Sundering Cleave.", impact = "Higher values need more blocks for a full split.")
    int fallbackMaxStacks = 5;
    @ConfigDoc(value = "Share of the armor strip also taken from armor toughness without Sundering Cleave.", impact = "Higher values cut toughness too.")
    double toughnessRatio = 0.5D;
    @ConfigDoc(value = "Ticks a stack lasts when you do not hold Sundering Cleave.", impact = "Higher values keep armor split longer.")
    int fallbackStackTicks = 100;
  }
}
