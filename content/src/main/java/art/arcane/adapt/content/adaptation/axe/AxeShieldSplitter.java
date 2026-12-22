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

package art.arcane.adapt.content.adaptation.axe;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.advancement.AdaptAdvancement;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.AdaptationConfig;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.content.Skill;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.content.skill.AxesDeclarations;
import art.arcane.adapt.platform.advancement.AdvancementFrame;
import art.arcane.adapt.platform.advancement.AdvancementVisibility;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

public class AxeShieldSplitter extends SimpleAdaptation<AxeShieldSplitter.Config> {
  public static final Id ID = Id.adapt("axe/shield_splitter");
  private static final Id SHIELD = Id.minecraft("shield");
  private static final Id OAK_PLANKS = Id.minecraft("oak_planks");
  /** One half of a split shield: a plank plate about half a shield wide. */
  private static final Vec3 SHIELD_HALF = new Vec3(0.28D, 0.62D, 0.06D);
  private final Map<UUID, PendingDisable> pendingDisables = playerState();

  public AxeShieldSplitter() {
    super(ID);
    registerConfiguration(Config.class);
    setIcon(Id.minecraft("shield"));
    registerAdvancement(AdaptAdvancement.builder()
        .icon(Id.minecraft("shield"))
        .key("challenge_axe_shield_splitter_250")
        .frame(AdvancementFrame.CHALLENGE)
        .visibility(AdvancementVisibility.PARENT_GRANTED)
        .build());
    registerMilestone("challenge_axe_shield_splitter_250", "axe.shield-splitter.shields-broken", 250, 700);
  }

  @Override
  public void addStats(int level, StatLines v) {
    statLore(v, TextFormat.YELLOW, "+ ", Format.duration(getDisableTicks(level) * 50D, 1), 1);
    statLore(v, TextFormat.RED, "+ ", Format.pc(getBonusDamagePct(level), 0), 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext combat = resolveMeleeContext(e, ItemKinds::isAxe);
    if (combat == null) {
      return;
    }

    if (isActivelyBlocking(combat.target())) {
      split(e, combat.attacker(), combat.target(), combat.level(), true);
    }
  }

  /**
   * Splits the shield of a blocking {@code target} that a thrown axe of {@code p} is striking in {@code e}. The throw
   * deals the bonus damage only with the Hurler Mastery.
   */
  void splitThrown(EntityDamageByEntityEvent e, PlayerRef p, LivingRef target) {
    int level = getActiveDamageLevel(p, target);
    if (level > 0 && isActivelyBlocking(target)) {
      boolean hurled = Hurler.bonus(this, p);
      split(e, p, target, level, hurled);
      if (hurled) {
        Hurler.bite(this, p, target);
      }
    }
  }

  /**
   * Lowers the raised shield of {@code target} as Shield Splitter does: a blocking player's shield goes on cooldown for
   * at least {@code ticks}, a mob holding one up drops it. False when the target is not blocking, the attacker may not
   * damage it, or Shield Splitter is not registered.
   */
  public static boolean disable(PlayerRef attacker, LivingRef target, int ticks) {
    AxeShieldSplitter splitter = AdaptApi.content().adaptation(ID).filter(AxeShieldSplitter.class::isInstance)
        .map(AxeShieldSplitter.class::cast).orElse(null);
    if (splitter == null || !splitter.isActivelyBlocking(target) || !splitter.canDamageTarget(attacker, target)) {
      return false;
    }
    if (target instanceof PlayerRef blocker) {
      blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks));
    }
    target.stopUsingItem();
    return true;
  }

  /** The Shield Splitter adaptation registered under {@code skill}, or null when it has none. */
  static @Nullable AxeShieldSplitter of(Skill<?> skill) {
    for (Adaptation<?> adaptation : skill.getAdaptations()) {
      if (adaptation instanceof AxeShieldSplitter splitter) {
        return splitter;
      }
    }
    return null;
  }

  private void split(EntityDamageByEntityEvent e, PlayerRef p, LivingRef target, int level, boolean bonus) {
    if (bonus) {
      e.setDamage(e.damage() * (1D + getBonusDamagePct(level)));
    }

    if (target instanceof PlayerRef blocker) {
      int ticks = getDisableTicks(level);
      PendingDisable pending = new PendingDisable(p.uuid());
      pendingDisables.put(blocker.uuid(), pending);
      if (!AdaptApi.scheduler().runEntity(blocker, () -> finishShieldDisable(blocker, ticks, pending), 1)) {
        pendingDisables.remove(blocker.uuid(), pending);
      }
    }

    Loc struck = target.location().add(0D, target.height() * 0.6D, 0D);
    Loc facing = p.location();
    FxArgs split = facing == null ? FxArgs.EMPTY : FxArgs.builder().vector("direction", facing.direction()).build();
    Vec3 flat = facing == null ? Vec3.ZERO
        : new Vec3(facing.x() - target.location().x(), 0D, facing.z() - target.location().z());
    Vec3 out = flat.lengthSquared() < 1.0E-6D ? Vec3.ZERO : flat.normalize();
    Loc shield = struck.add(out.multiply(0.4D));
    double drop = target.height() * 0.6D;
    cue(struck, new FxCue(AxesDeclarations.CUE_SHIELD_SPLIT, split), FxPriority.COMBAT, FxKind.AESTHETIC, p,
        (FxEmitter fallback) -> {
          fallback.burst(Particles.CRIT, 4, 0.2D)
              .chord(Sounds.BLOCK_WOOD_BREAK, 0.9F, 0.75F, Sounds.ITEM_AXE_STRIP, 0.5F, 0.7F);
          AxeShards.blocks(this, p, shield, out, OAK_PLANKS, 2, SHIELD_HALF, 0.5D, drop, 18);
          AxeShards.pack(this, p, shield, out, PackLook.PLATE, SkillMaterial.AXES_BARK, 2, SHIELD_HALF, 0.5D, drop, 6, 6);
        });

    AdaptApi.scheduler().runEntity(p, () -> rewardBreak(p));
  }

  private void rewardBreak(PlayerRef p) {
    if (!p.isOnline()) {
      return;
    }
    addStat(p, "axe.shield-splitter.shields-broken", 1);
    xp(p, getConfig().xpPerBreak);
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  @ReceiveCancelledEvents
  public void onOutcome(EntityDamageByEntityEvent e) {
    if (!(e.entity() instanceof PlayerRef blocker)) {
      return;
    }
    PendingDisable pending = pendingDisables.get(blocker.uuid());
    if (pending != null && e.damager() != null && pending.attackerId().equals(e.damager().uuid())) {
      pending.cancelled = e.isCancelled();
    }
  }

  private void finishShieldDisable(PlayerRef blocker, int ticks, PendingDisable pending) {
    pendingDisables.remove(blocker.uuid(), pending);
    if (!isRuntimeRegistered() || pending.cancelled || !blocker.isOnline() || !blocker.isValid() || blocker.isDead()) {
      return;
    }
    blocker.setCooldown(SHIELD, Math.max(blocker.cooldownTicks(SHIELD), ticks - 1));
  }

  private boolean isActivelyBlocking(LivingRef target) {
    if (target instanceof PlayerRef blocker) {
      return blocker.isBlocking();
    }
    return target.isHandRaised() && hasShield(target);
  }

  private boolean hasShield(LivingRef target) {
    return target.equipment(EquipmentSlot.OFF_HAND).type().equals(SHIELD)
        || target.equipment(EquipmentSlot.MAIN_HAND).type().equals(SHIELD);
  }

  private int getDisableTicks(int level) {
    return Math.max(20, (int) Math.round(getConfig().disableTicksBase + (getLevelPercent(level) * getConfig().disableTicksFactor)));
  }

  private double getBonusDamagePct(int level) {
    return getConfig().bonusDamagePctBase + (getLevelPercent(level) * getConfig().bonusDamagePctFactor);
  }

  private static final class PendingDisable {
    private final UUID attackerId;
    private volatile boolean cancelled;

    private PendingDisable(UUID attackerId) {
      this.attackerId = attackerId;
    }

    private UUID attackerId() {
      return attackerId;
    }
  }

  @ConfigDescription("Axe hits on blocking foes disable their shield longer and deal bonus damage.")
  protected static class Config extends AdaptationConfig {
    @ConfigDoc(value = "Base shield-disable duration in ticks before level scaling.", impact = "Higher values keep struck shields disabled longer.")
    double disableTicksBase = 60;
    @ConfigDoc(value = "Extra shield-disable ticks granted by leveling.", impact = "Higher values extend shield-disable duration with level.")
    double disableTicksFactor = 60;
    @ConfigDoc(value = "Base bonus damage fraction against a blocking target.", impact = "Higher values punish blocking foes harder at low levels.")
    double bonusDamagePctBase = 0.15;
    @ConfigDoc(value = "Extra bonus damage fraction granted by leveling.", impact = "Higher values reward leveling with more damage against blockers.")
    double bonusDamagePctFactor = 0.35;
    @ConfigDoc(value = "XP granted per shield broken open.", impact = "Higher values accelerate skill progression from splitting shields.")
    double xpPerBreak = 5;

    public Config() {
      baseCost = 2;
      costFactor = 0.5;
      maxLevel = 4;
      initialCost = 1;
    }
  }
}
