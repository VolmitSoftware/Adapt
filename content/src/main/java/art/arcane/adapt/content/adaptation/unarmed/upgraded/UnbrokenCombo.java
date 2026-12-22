package art.arcane.adapt.content.adaptation.unarmed.upgraded;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityDamage;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.MutationCue;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.SkillUpgrade;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedCombo;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedComboChain;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedDisarm;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedHands;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressure;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedPressurePoint;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.ItemEntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Combo Chain and Pressure Point fused: bare-hand hits build combo stacks that taking a hit no longer lets lapse, and
 * every hit slows the target by one amplifier per stack. A sneaking hit at full stacks is the finisher.
 */
public class UnbrokenCombo extends SkillUpgrade<UnbrokenCombo.Config> {
  public static final Id ID = Id.adapt("unarmed/upgrade/unbroken_combo");

  private static final int HOTBAR_SLOTS = 9;
  private static final int STORAGE_SLOTS = 36;
  public final UnarmedCombo combo = new UnarmedCombo(this, playerState());
  private final Cooldowns finisherCooldown = cooldowns();
  private final Map<UUID, Long> finishers = playerState();
  private static final Map<String, FinisherListener> FINISHER_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<Id, BiConsumer<PlayerRef, LivingRef>> MAXED_LISTENERS = new ConcurrentHashMap<>();

  /** Told after a finisher lands, with the stacks it spent. */
  @FunctionalInterface
  public interface FinisherListener {
    void finished(PlayerRef p, EntityDamageByEntityEvent hit, int stacks);
  }

  public UnbrokenCombo() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("chainmail_chestplate"));
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxStacks(level), 1);
    statLore(v, Format.f(getDamagePerStack(level), 1), 2);
    statLore(v, getMaxSlownessAmplifier(level) + 1, 3);
    statLore(v, Format.f(getFinisherDamagePerStack(level), 1), 4);
    statLore(v, getFinisherWeaknessAmplifier(level) + 1, 5);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration((double) getConfig().finisherCooldownMillis, 1), 6);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    if (UnarmedHands.weapon(p, p.inventory().mainHand())) {
      combo.drop(p);
      return;
    }

    long now = System.currentTimeMillis();
    int level = attack.level();
    int maxStacks = getMaxStacks(level);
    long windowMillis = getComboWindowMillis(level);
    int connected = combo.connected(p, e.entity().uuid());
    int previous = connected >= 0 ? connected : combo.stacks(p, windowMillis, now);
    if (p.isSneaking() && previous >= maxStacks && attack.target() instanceof LivingRef finished
        && finisherCooldown.isReady(p.uuid(), getConfig().finisherCooldownMillis)) {
      finish(p, finished, e, previous, level);
      return;
    }
    int stacks = connected >= 0 ? combo.stacks(p, windowMillis, now) : combo.build(p, maxStacks, windowMillis, now);
    double bonus = stacks * getDamagePerStack(level);
    e.setDamage(e.damage() + bonus);
    if (connected < 0) {
      UnarmedComboChain.feedback(this, p, e.entity().location(), stacks, maxStacks);
    }
    if (attack.target() instanceof LivingRef victim) {
      if (connected < 0) {
        slow(p, victim, stacks, level);
      }
      if (stacks >= maxStacks && previous < maxStacks) {
        for (BiConsumer<PlayerRef, LivingRef> listener : MAXED_LISTENERS.values()) {
          listener.accept(p, victim);
        }
      }
    }
    xpOn(p, attack.target(), bonus * getConfig().xpPerBonusDamage);
    addStat(p, "unarmed.unbroken-combo.combo-hits", 1);
    cue(p, stacks >= maxStacks && previous < maxStacks ? MutationCue.BOON : MutationCue.FIGHT);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (!(e.entity() instanceof PlayerRef p) || e.finalDamage() <= 0) {
      return;
    }

    int level = getActiveLevel(p);
    if (level > 0) {
      combo.hold(p, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    InteractAction action = e.action();
    if (action != InteractAction.LEFT_CLICK_AIR && action != InteractAction.LEFT_CLICK_BLOCK) {
      return;
    }

    PlayerRef p = e.player();
    if (!hasActiveAdaptation(p) || UnarmedHands.weapon(p, p.inventory().mainHand())) {
      return;
    }

    int level = getActiveLevel(p);
    combo.slipped(p, getMaxStacks(level), getComboWindowMillis(level), getConfig().missResetGraceMillis,
        System.currentTimeMillis());
  }

  /** A bare-hand punch into the target's hurt immunity fires no damage event, so it is counted here. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(PrePlayerAttackEntityEvent e) {
    if (!e.willAttack() || !(e.attacked() instanceof LivingRef target) || !UnarmedCombo.immune(target)) {
      return;
    }

    PlayerRef p = e.player();
    int level = getActiveLevel(p);
    if (level <= 0 || UnarmedHands.weapon(p, p.inventory().mainHand()) || !canDamageTarget(p, target)) {
      return;
    }

    int maxStacks = getMaxStacks(level);
    int stacks = combo.connect(p, target.uuid(), maxStacks, getComboWindowMillis(level), System.currentTimeMillis());
    if (stacks > 0) {
      UnarmedComboChain.feedback(this, p, target.location(), stacks, maxStacks);
      slow(p, target, stacks, level);
    }
  }

  /** Spends the full combo in one blow: bonus damage per stack, Weakness, and the target's held item taken away. */
  private void finish(PlayerRef p, LivingRef victim, EntityDamageByEntityEvent e, int stacks, int level) {
    combo.spend(p);
    finishers.put(p.uuid(), e.dispatchId());
    markFinisher(p);
    e.setDamage(e.damage() + strike(p, victim, stacks, level, 1D));
    for (FinisherListener listener : FINISHER_LISTENERS.values()) {
      listener.finished(p, e, stacks);
    }
  }

  private void markFinisher(PlayerRef p) {
    finisherCooldown.mark(p.uuid(), getConfig().finisherCooldownMillis);
    HudStatus.cooldown(p, this, getConfig().finisherCooldownMillis);
  }

  /** Weakness, disarm and effects of a finisher at {@code stacks}; returns the bonus damage for the caller to deal. */
  private double strike(PlayerRef p, LivingRef victim, int stacks, int level, double damageScale) {
    double bonus = stacks * getFinisherDamagePerStack(level) * damageScale;
    victim.addEffect(EffectInstance.of(UnarmedPressure.WEAKNESS, getConfig().finisherWeaknessTicks, getFinisherWeaknessAmplifier(level)));
    disarm(p, victim);
    cue(victim.location().add(0D, 1D, 0D), new FxCue(UnarmedDeclarations.cue("finisher"),
            FxArgs.builder().integer("stacks", stacks).entity("victim", victim.uuid()).build()), FxPriority.COMBAT,
        FxKind.AESTHETIC, p, (FxEmitter fx) -> fx.particle(Particles.CRIT, 16, 0D, 0D, 0D, 0.4D, 0.1D)
            .particle(Particles.SWEEP_ATTACK, 1, 0D, 0D, 0D, 0D, 0D)
            .chord(Sounds.ENTITY_PLAYER_ATTACK_STRONG, 1.0F, 0.7F, Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.8F, 1.2F));
    xpOn(p, victim, bonus * getConfig().xpPerBonusDamage);
    addStat(p, "unarmed.unbroken-combo.finishers", 1);
    cue(p, MutationCue.BOON);
    return bonus;
  }

  private int slow(PlayerRef p, LivingRef victim, int stacks, int level) {
    int slowAmplifier = UnarmedPressure.stack(victim, UnarmedPressure.SLOWNESS,
        Math.min(getMaxSlownessAmplifier(level), stacks - 1), getConfig().slownessDurationTicks);
    UnarmedPressurePoint.strikeFx(this, p, victim, slowAmplifier, false);
    return slowAmplifier;
  }

  /**
   * Mobs drop what they hold at their own death drop chance and never when farmed; otherwise it is only taken. Players
   * never lose it: the item moves to a free slot of their own inventory, or swaps with the next hotbar slot.
   */
  private void disarm(PlayerRef p, LivingRef victim) {
    EquipmentSlot hand = UnarmedDisarm.heldSlot(victim);
    if (hand == null || Minions.isMinion(victim)) {
      return;
    }
    ItemRef empty = AdaptApi.platform().host().items().empty();
    ItemRef held = victim.equipment(hand).copy();
    if (victim instanceof PlayerRef holder) {
      UnarmedFx.flyIn(held, holder.eyeLocation(), holder);
      stow(holder, hand, held, empty);
      return;
    }
    victim.setEquipment(hand, empty);
    if (!Mutations.farmed(p, victim) && UnarmedDisarm.dropsTaken(victim, hand)) {
      ItemEntityRef dropped = victim.world().dropItemNaturally(victim.location().add(0D, 0.4D, 0D).position(), held);
      dropped.setPickupDelay(getConfig().disarmPickupDelayTicks);
      UnarmedFx.flyTo(held, victim.eyeLocation(), dropped.location());
    }
  }

  private static void stow(PlayerRef holder, EquipmentSlot hand, ItemRef held, ItemRef empty) {
    PlayerInventoryRef inventory = holder.inventory();
    int heldSlot = inventory.heldSlot();
    for (int slot = 0; slot < STORAGE_SLOTS; slot++) {
      ItemRef there = inventory.item(slot);
      if (slot != heldSlot && (there == null || there.type().isAir())) {
        inventory.setItem(slot, held);
        inventory.setHand(handOf(hand), empty);
        return;
      }
    }
    if (hand == EquipmentSlot.MAIN_HAND) {
      int next = (heldSlot + 1) % HOTBAR_SLOTS;
      ItemRef swapped = inventory.item(next);
      inventory.setItem(next, held);
      inventory.setMainHand(swapped);
    }
  }

  private static Hand handOf(EquipmentSlot slot) {
    return slot == EquipmentSlot.OFF_HAND ? Hand.OFF_HAND : Hand.MAIN_HAND;
  }

  /** Builds {@code count} combo stacks for the player as that many bare-hand hits would; false without this upgrade. */
  public boolean addStacks(PlayerRef p, int count) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return false;
    }
    long now = System.currentTimeMillis();
    for (int stack = 0; stack < count; stack++) {
      combo.build(p, getMaxStacks(level), getComboWindowMillis(level), now);
    }
    return true;
  }

  /** Whether {@code hit} was {@code p}'s finisher, so no other sneak-punch effect takes it. */
  public boolean finished(PlayerRef p, EntityDamageByEntityEvent hit) {
    Long finisher = finishers.get(p.uuid());
    return finisher != null && finisher == hit.dispatchId();
  }

  /** The player's live combo stacks; 0 without this upgrade or a combo. */
  public int stacks(PlayerRef p) {
    int level = getActiveLevel(p);
    return level <= 0 ? 0 : combo.stacks(p, getComboWindowMillis(level), System.currentTimeMillis());
  }

  /** Builds one stack as a bare-hand hit on {@code target} would; the new count, 0 without this upgrade. */
  public int addStack(PlayerRef player, LivingRef target) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0 : combo.build(player, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
  }

  /** The damage the player's live stacks add to a bare-hand hit. */
  public double bonus(PlayerRef p) {
    int level = getActiveLevel(p);
    return level <= 0 ? 0D : stacks(p) * getDamagePerStack(level);
  }

  /**
   * Counts a hit that was not bare-handed: one stack, the combo kept alive and its Slowness on {@code target}. Returns
   * {@code share} of the bonus a bare-hand hit would add now, for the caller to deal; 0 without this upgrade.
   */
  public double countHit(PlayerRef player, LivingRef target, double share) {
    int level = getActiveLevel(player);
    if (level <= 0) {
      return 0D;
    }
    int stacks = combo.build(player, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
    slow(player, target, stacks, level);
    return stacks * getDamagePerStack(level) * share;
  }

  /** Treats the swing in progress as a landed hit, so the missed-swing check does not drop the combo. */
  public void excuseSwing(PlayerRef p) {
    int level = getActiveLevel(p);
    if (level > 0) {
      combo.hold(p, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
    }
  }

  /** Sets the live combo to {@code stacks}, capped at the player's maximum; 0 or less ends it. */
  public void setStacks(PlayerRef p, int stacks) {
    int level = getActiveLevel(p);
    if (level <= 0) {
      return;
    }
    if (stacks <= 0) {
      combo.spend(p);
      return;
    }
    combo.open(p, stacks, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
  }

  /** Clears the finisher cooldown. */
  public void readyFinisher(PlayerRef p) {
    finisherCooldown.clear(p.uuid());
  }

  /**
   * The finisher's damage per stack, Weakness and disarm at {@code stacks} onto {@code hit}, scaled by
   * {@code damageScale}. Spends no stacks, marks no cooldown, and leaves {@link #finished} false for the hit.
   */
  public void finisherAt(PlayerRef p, LivingRef target, EntityDamageByEntityEvent hit, int stacks, double damageScale) {
    int level = getActiveLevel(p);
    if (level > 0 && stacks > 0) {
      hit.setDamage(hit.damage() + strike(p, target, stacks, level, damageScale));
    }
  }

  /**
   * Lands the player's finisher on {@code target} at full stacks outside a hit, when Unbroken Combo is learned, its
   * cooldown is ready and the target may be hurt. Marks the cooldown; {@code keepStacks} leaves the live combo alone.
   */
  public static boolean finish(PlayerRef player, LivingRef target, boolean keepStacks) {
    UnbrokenCombo upgrade = AdaptApi.content().adaptation(ID).filter(UnbrokenCombo.class::isInstance)
        .map(UnbrokenCombo.class::cast).orElse(null);
    int level = upgrade == null || !upgrade.isEnabled() ? 0 : upgrade.getActiveLevel(player);
    if (level <= 0 || !upgrade.finisherCooldown.isReady(player.uuid(), upgrade.getConfig().finisherCooldownMillis)
        || !upgrade.canDamageTarget(player, target)) {
      return false;
    }
    if (!keepStacks) {
      upgrade.combo.spend(player);
    }
    upgrade.markFinisher(player);
    AbilityDamage.deal(target, upgrade.strike(player, target, upgrade.getMaxStacks(level), level, 1D), player);
    return true;
  }

  /** Told after each finisher; registering the same key again replaces the listener. */
  public static Subscription onFinisher(String key, FinisherListener finisher) {
    FINISHER_LISTENERS.put(key, finisher);
    return () -> FINISHER_LISTENERS.remove(key, finisher);
  }

  /** Told after each finisher without the stacks it spent; registering the same key again replaces the listener. */
  public static Subscription onFinisher(String key, BiConsumer<PlayerRef, EntityDamageByEntityEvent> finisher) {
    return onFinisher(key, (PlayerRef p, EntityDamageByEntityEvent hit, int stacks) -> finisher.accept(p, hit));
  }

  /** Told after each finisher with the stacks it spent, until the subscription is cancelled. */
  public static Subscription onFinisher(FinisherListener listener) {
    return onFinisher("listener:" + System.identityHashCode(listener), listener);
  }

  /** Told when a hit brings the combo to its top stack on a creature; the same key again replaces the listener. */
  public static void onMaxed(Id key, BiConsumer<PlayerRef, LivingRef> listener) {
    MAXED_LISTENERS.put(key, listener);
  }

  double getFinisherDamagePerStack(int level) {
    return getConfig().finisherDamagePerStackBase + (level * getConfig().finisherDamagePerStackPerLevel);
  }

  int getFinisherWeaknessAmplifier(int level) {
    return Math.max(0, Math.min(getConfig().finisherWeaknessMaxAmplifier, level - 1));
  }

  public int getMaxStacks(int level) {
    return Math.max(1, getConfig().maxStacksBase + (level * getConfig().maxStacksPerLevel));
  }

  double getDamagePerStack(int level) {
    return getConfig().damagePerStackBase + (level * getConfig().damagePerStackPerLevel);
  }

  public long getComboWindowMillis(int level) {
    return Math.max(250L, (long) (getConfig().comboWindowMillisBase + (level * getConfig().comboWindowMillisPerLevel)));
  }

  int getMaxSlownessAmplifier(int level) {
    return Math.max(0, getConfig().maxSlownessAmplifierBase + level);
  }

  @ConfigDescription("Combo stacks survive being hit, each stack slows the target, and a sneaking hit at full stacks spends them all.")
  public static class Config extends SkillUpgrade.Config {
    @ConfigDoc(value = "Most combo stacks before level scaling.", impact = "Higher values allow longer combos.")
    int maxStacksBase = 4;
    @ConfigDoc(value = "Most combo stacks added per level.", impact = "Higher values reward higher levels with longer combos.")
    int maxStacksPerLevel = 2;
    @ConfigDoc(value = "Bonus damage per stack before level scaling.", impact = "Higher values make every stack hit harder.")
    double damagePerStackBase = 0.4;
    @ConfigDoc(value = "Bonus damage per stack added per level.", impact = "Higher values reward higher levels more.")
    double damagePerStackPerLevel = 0.15;
    @ConfigDoc(value = "Time a combo survives without a hit before level scaling, in milliseconds. Being hit restarts it.", impact = "Higher values keep combos alive between punches.")
    double comboWindowMillisBase = 2200;
    @ConfigDoc(value = "Combo window added per level, in milliseconds.", impact = "Higher values keep combos alive longer at higher levels.")
    double comboWindowMillisPerLevel = 400;
    @ConfigDoc(value = "Time after the last hit before a missed swing costs one stack, and between misses that cost one, in milliseconds.", impact = "Higher values forgive more missed swings.")
    long missResetGraceMillis = 280;
    @ConfigDoc(value = "Highest slowness amplifier before adding the level.", impact = "Higher values let long combos slow targets more.")
    int maxSlownessAmplifierBase = 0;
    @ConfigDoc(value = "Slowness duration per hit, in ticks.", impact = "Higher values keep targets slowed for longer.")
    int slownessDurationTicks = 60;
    @ConfigDoc(value = "Skill XP per point of bonus damage.", impact = "Higher values reward long combos.")
    double xpPerBonusDamage = 4;
    @ConfigDoc(value = "Finisher damage per stack spent before level scaling.", impact = "Higher values make a full combo end harder.")
    double finisherDamagePerStackBase = 0.5;
    @ConfigDoc(value = "Finisher damage per stack spent added per level.", impact = "Higher values reward higher levels more.")
    double finisherDamagePerStackPerLevel = 0.3;
    @ConfigDoc(value = "Highest Weakness amplifier a finisher applies; 0 is Weakness I.", impact = "Higher values weaken finished targets more.")
    int finisherWeaknessMaxAmplifier = 1;
    @ConfigDoc(value = "Weakness duration after a finisher, in ticks.", impact = "Higher values keep finished targets weak longer.")
    int finisherWeaknessTicks = 100;
    @ConfigDoc(value = "Time between finishers, in milliseconds.", impact = "Higher values make finishers rarer.")
    long finisherCooldownMillis = 8000;
    @ConfigDoc(value = "Ticks before a mob can pick its dropped item up again.", impact = "Higher values keep disarmed mobs empty-handed longer.")
    int disarmPickupDelayTicks = 60;
  }
}
