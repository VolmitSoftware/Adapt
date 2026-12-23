/*------------------------------------------------------------------------------
 -   Adapt is a Skill/Integration plugin  for Minecraft Bukkit Servers
 -   Copyright (c) 2022 Arcane Arts (Volmit Software)
 -
 -   This program is free software: you can redistribute it and/or modify
 -   it under the terms of the GNU General Public License as published by
 -   the Free Software Foundation, either version 3 of the License, or
 -   (at your option) any later version.
 -
 -   This program is distributed in the hope that it will be useful,
 -   but WITHOUT ANY WARRANTY; without even the implied warranty of
 -   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 -   GNU General Public License for more details.
 -
 -   You should have received a copy of the GNU General Public License
 -   along with this program.  If not, see <https://www.gnu.org/licenses/>.
 -----------------------------------------------------------------------------*/

package art.arcane.adapt.content.adaptation.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.FxTimeline;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.fx.Looks;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PrePlayerAttackEntityEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.ObjIntConsumer;

public class UnarmedComboChain extends SimpleAdaptation<UnarmedComboChain.Config> {
  public static final Id ID = Id.adapt("unarmed/combo_chain");
  private static final Map<Id, ObjIntConsumer<EntityDamageByEntityEvent>> HIT_LISTENERS = new ConcurrentHashMap<>();
  private static final Map<String, BiConsumer<PlayerRef, EntityDamageByEntityEvent>> TOP_LISTENERS = new ConcurrentHashMap<>();
  public final UnarmedCombo combo = new UnarmedCombo(this, playerState());

  public UnarmedComboChain() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("chainmail_boots"));
    setInterval(1800);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("iron_ingot"))
        .key("challenge_unarmed_combo_5k")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_unarmed_combo_5k", "unarmed.combo-chain.total-combo-hits", 5000, 400);
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("blaze_powder"))
        .key("challenge_unarmed_combo_10")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("blaze_rod"))
        .key("challenge_unarmed_combo_25")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, getMaxStacks(level), 1);
    statLore(v, Format.f(getDamagePerStack(level), 1), 2);
    statLore(v, TextFormat.YELLOW, "* ", Format.duration(getComboWindowMillis(level), 1), 3);
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.AttackContext attack = resolveAttackContext(e);
    if (attack == null) {
      return;
    }

    PlayerRef p = attack.attacker();
    ItemRef hand = p.inventory().mainHand();
    if (UnarmedHands.weapon(p, hand)) {
      combo.drop(p);
      return;
    }

    long now = System.currentTimeMillis();
    int level = attack.level();
    int maxStacks = getMaxStacks(level);
    long window = getComboWindowMillis(level);
    int connected = combo.connected(p, e.entity().uuid());
    int previous = connected >= 0 ? connected : combo.stacks(p, window, now);
    int stacks = connected >= 0 ? combo.stacks(p, window, now)
        : Rushdown.opens(this, p, window, now)
        ? combo.open(p, getConfig().masteryRushdownOpeningStacks, maxStacks, window, now)
        : combo.build(p, maxStacks, window, now);

    double bonus = stacks * getDamagePerStack(level);
    e.setDamage(e.damage() + bonus);
    if (connected < 0) {
      feedback(this, p, e.entity().location(), stacks, maxStacks);
    }
    xp(p, UnarmedXp.credited(this, p, e.entity(), bonus) * getConfig().xpPerBonusDamage);
    addStat(p, "unarmed.combo-chain.total-combo-hits", 1);
    for (ObjIntConsumer<EntityDamageByEntityEvent> listener : HIT_LISTENERS.values()) {
      listener.accept(e, stacks);
    }
    if (stacks >= maxStacks && previous < maxStacks) {
      for (BiConsumer<PlayerRef, EntityDamageByEntityEvent> listener : TOP_LISTENERS.values()) {
        listener.accept(p, e);
      }
    }

    if (stacks >= 10) {
      grantOnce(p, "challenge_unarmed_combo_10");
    }
    if (combo.hits(p) >= 25) {
      grantOnce(p, "challenge_unarmed_combo_25");
    }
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
      feedback(this, p, target.location(), stacks, maxStacks);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageEvent e) {
    if (e.entity() instanceof PlayerRef p && e.finalDamage() > 0 && masterworked(p) && getActiveLevel(p) > 0) {
      hold(p);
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

    combo.missed(p, getConfig().missResetGraceMillis, System.currentTimeMillis());
  }

  /** Combo Chain when it is registered, enabled and learned by {@code p}, else null. */
  public static @Nullable UnarmedComboChain learned(PlayerRef p) {
    UnarmedComboChain chain = AdaptApi.content().adaptation(ID).filter(UnarmedComboChain.class::isInstance)
        .map(UnarmedComboChain.class::cast).orElse(null);
    return chain != null && chain.isEnabled() && chain.getActiveLevel(p) > 0 ? chain : null;
  }

  /** The player's live combo stacks; 0 without a combo. */
  public int stacks(PlayerRef p) {
    return combo.stacks(p, getComboWindowMillis(getActiveLevel(p)), System.currentTimeMillis());
  }

  /** Adds {@code stacks} to the player's combo as that many landed hits would; nothing when not learned. */
  public void grant(PlayerRef p, int stacks) {
    int level = getActiveLevel(p);
    for (int added = 0; level > 0 && added < stacks; added++) {
      combo.build(p, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
    }
  }

  /** Whether the player's live combo sits at its stack cap. */
  public boolean full(PlayerRef p) {
    return stacks(p) >= getMaxStacks(getActiveLevel(p));
  }

  /** Restarts the window of the player's live combo without adding a stack. */
  public void hold(PlayerRef p) {
    int level = getActiveLevel(p);
    combo.hold(p, getMaxStacks(level), getComboWindowMillis(level), System.currentTimeMillis());
  }

  /** Restarts the window of the player's live combo, {@code extensionMillis} longer than usual until the next hit. */
  public void extend(PlayerRef p, long extensionMillis) {
    int level = getActiveLevel(p);
    combo.extend(p, getMaxStacks(level), getComboWindowMillis(level), extensionMillis, System.currentTimeMillis());
  }

  /** The damage the player's live stacks add to a bare-hand hit. */
  public double bonus(PlayerRef player) {
    int level = getActiveLevel(player);
    return level <= 0 ? 0D : stacks(player) * getDamagePerStack(level);
  }

  /** Told after each combo hit with the stack count it reached; the same key again replaces the listener. */
  public static void onComboHit(Id key, ObjIntConsumer<EntityDamageByEntityEvent> listener) {
    HIT_LISTENERS.put(key, listener);
  }

  /** Told when a hit brings the combo to its top stack; the same key again replaces the listener. */
  public static Subscription onTopStack(String key, BiConsumer<PlayerRef, EntityDamageByEntityEvent> hit) {
    TOP_LISTENERS.put(key, hit);
    return () -> TOP_LISTENERS.remove(key, hit);
  }

  /** The combo stacks Rushdown opens with, for its perk text. */
  public int rushdownOpeningStacks() {
    return getConfig().masteryRushdownOpeningStacks;
  }

  public int getMaxStacks(int level) {
    return Math.max(1, (int) Math.round(getConfig().maxStacksBase + (getLevelPercent(level) * getConfig().maxStacksFactor)));
  }

  private double getDamagePerStack(int level) {
    return getConfig().damagePerStackBase + (getLevelPercent(level) * getConfig().damagePerStackFactor);
  }

  public long getComboWindowMillis(int level) {
    return Math.max(250, (long) Math.round(getConfig().comboWindowMillisBase + (getLevelPercent(level) * getConfig().comboWindowMillisFactor)));
  }

  public static void feedback(Adaptation<?> owner, PlayerRef cause, Loc hitLocation, int stacks, int maxStacks) {
    FxCue counter = new FxCue(UnarmedDeclarations.cue("combo"), meterArgs(stacks, maxStacks,
        cause.location().position().subtract(hitLocation.position())));
    if (stacks >= maxStacks) {
      Loc center = hitLocation.add(0, 1, 0);
      Fx.cue(owner, center, counter, FxPriority.COMBAT, FxKind.FUNCTIONAL, cause,
          (FxEmitter fx) -> fx.sound(Sounds.BLOCK_ANVIL_PLACE, 0.55F, 1.7F));
      if (UnarmedFx.registered()) {
        return;
      }
      Looks.gatherRig(owner, center.add(0, -1, 0), 0.8D, 2.2D, 10, Rgb.of(0xF2C14E), FxKind.FUNCTIONAL, cause);
      Fx.now(owner, center, FxPriority.COMBAT, FxKind.FUNCTIONAL, cause).sound(Sounds.ENTITY_PLAYER_ATTACK_CRIT, 0.6F, 1.9F);
      return;
    }

    float pitch = Math.min(2.0F, 0.85F + (stacks * 0.09F));
    ParticleSpec tier = stacks >= (maxStacks * 0.6D) ? Particles.WAX_ON : Particles.CRIT;
    int count = 4 + Math.min(14, stacks * 2);
    Fx.cue(owner, hitLocation.add(0, 0.9, 0), counter, FxPriority.COMBAT, FxKind.FUNCTIONAL, cause, (FxEmitter fx) -> {
      fx.particle(tier, count, 0, 0, 0, 0.22D, 0.1D).sound(Sounds.ENTITY_EXPERIENCE_ORB_PICKUP, 0.55F, pitch);
      if (stacks >= maxStacks - 1) {
        fx.particle(Particles.WAX_ON, 2, 0, 1.0D, 0, 0.2D, 0.05D);
      }
    });
  }

  /**
   * The span encodes the fraction of the combo built in degrees for older clients. A positive lock marks a full chain.
   * The direction runs from the target to the attacker, so the mark is drawn in front of the body.
   */
  static FxArgs meterArgs(int stacks, int maxStacks, Vec3 toAttacker) {
    double fill = maxStacks <= 0 ? 1D : Math.min(1D, stacks / (double) maxStacks);
    Rgb tint = new Rgb((int) Math.round(230 + (25 * fill)), (int) Math.round(200 - (120 * fill)), (int) Math.round(120 - (90 * fill)));
    return FxArgs.builder().integer("stacks", stacks).integer("max", maxStacks)
        .number("span", 360D * fill).integer("meter", Math.max(3, (int) Math.round(18 * fill)))
        .integer("sparks", 3 + Math.min(14, stacks * 2)).number("spread", 0.12D + (0.03D * Math.min(10, stacks)))
        .integer("lock", stacks >= maxStacks ? 14 : 0).number("pitch", Math.min(2D, 0.85D + (stacks * 0.09D)))
        .color("tint", tint).vector("direction", new Vec3(toAttacker.x(), 0D, toAttacker.z())).build();
  }

  static void brokenFx(Adaptation<?> owner, PlayerRef cause, Loc loc) {
    Fx.cue(owner, loc, FxCue.of(UnarmedDeclarations.cue("combo_drop")), FxPriority.TRANSITION, FxKind.FUNCTIONAL, cause,
        (FxEmitter fx) -> fx.particle(Particles.SMOKE, 2, 0, 0, 0, 0.05D, 0.01D));
    if (UnarmedFx.registered()) {
      return;
    }
    FxTimeline.at(owner, loc, FxKind.FUNCTIONAL, cause)
        .duration(3)
        .priority(FxPriority.TRANSITION)
        .frame((fx, tick, progress) -> fx.sound(Sounds.BLOCK_NOTE_BLOCK_BASS, 0.4F, (float) (1.2D - (0.5D * progress))))
        .start();
  }

  @ConfigDescription("Consecutive unarmed hits build combo stacks for increased punch damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Controls Max Stacks Base for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxStacksBase = 2;
    @ConfigDoc(value = "Controls Max Stacks Factor for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double maxStacksFactor = 8;
    @ConfigDoc(value = "Controls Damage Per Stack Base for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerStackBase = 0.2;
    @ConfigDoc(value = "Controls Damage Per Stack Factor for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double damagePerStackFactor = 0.85;
    @ConfigDoc(value = "Controls Combo Window Millis Base for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double comboWindowMillisBase = 1300;
    @ConfigDoc(value = "Controls Combo Window Millis Factor for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double comboWindowMillisFactor = 1400;
    @ConfigDoc(value = "Controls Miss Reset Grace Millis for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    long missResetGraceMillis = 280;
    @ConfigDoc(value = "Controls Xp Per Bonus Damage for the Unarmed Combo Chain adaptation.", impact = "Higher values usually increase intensity, limits, or frequency; lower values reduce it.")
    double xpPerBonusDamage = 4.1;
    @ConfigDoc(value = "Mastery Rushdown: combo stacks a sprinting first punch starts at.", impact = "Higher values open the combo stronger.")
    int masteryRushdownOpeningStacks = 3;

    public Config() {
      baseCost = 3;
      costFactor = 0.6;
      maxLevel = 6;
      initialCost = 2;
    }
  }
}
