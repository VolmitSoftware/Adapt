package art.arcane.adapt.content.mutation.pairs.ranged;

import art.arcane.adapt.api.content.ReceiveCancelledEvents;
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
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.projectile.BoltSpec;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.ranged.ProjectileMemo;
import art.arcane.adapt.content.adaptation.ranged.RangedFidelity;
import art.arcane.adapt.content.adaptation.ranged.RangedPairCues;
import art.arcane.adapt.content.adaptation.ranged.ShotFilter;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.ArrowPickup;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ranged leading Trag'Oul, first ability: with no arrows left, the bow fires bones from your inventory, and a bone
 * that hits drains health from the target to you. A bow cannot draw without ammunition, so a click looses the bone at
 * once at a set draw, at most once a second.
 */
public final class MarrowArrows extends PairAbility<MarrowArrows.Config> {
  private static final Id BONE = Id.minecraft("bone");
  private static final List<Id> AMMO = List.of(ArrowShots.ARROW, Id.minecraft("tipped_arrow"), Id.minecraft("spectral_arrow"));
  private static final ProjectileMemo<Boolean> BONES = ProjectileMemo.create();
  private final Map<UUID, Long> loosed = playerState();

  public MarrowArrows(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("bone"));
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().drainByLevel, level), 1), 1);
    statLore(v, Format.pc(byLevel(getConfig().damageShareByLevel, level), 0), 2);
  }

  @ReceiveCancelledEvents
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (!e.startsItemUse() || !ShotFilter.launcher(getConfig().launchers, e.item()) || getActiveLevel(player) <= 0
        || player.gameMode() == GameMode.CREATIVE || hasAmmo(player.inventory()) || !player.inventory().contains(BONE, 1)) {
      return;
    }
    long now = AdaptApi.clock().tick();
    Long last = loosed.get(player.uuid());
    if (last != null && now - last < getConfig().looseIntervalTicks) {
      return;
    }
    loosed.put(player.uuid(), now);
    HudStatus.cooldown(player, this, getConfig().looseIntervalTicks * 50L);
    int level = getActiveLevel(player);
    player.inventory().removeItem(BONE, 1);
    Vec3 aim = player.eyeLocation().direction().normalize().multiply(getConfig().boneSpeed);
    double damage = getConfig().arrowDamage * byLevel(getConfig().damageShareByLevel, level);
    ProjectileRef loosedBone = player.launchProjectile(ArrowShots.ARROW, (ProjectileRef bone) -> {
      bone.setVelocity(aim);
      bone.setDamage(damage);
      bone.setPickupRule(ArrowPickup.DISALLOWED);
      BONES.set(bone, true);
    });
    if (loosedBone != null) {
      RangedFidelity.adopt(loosedBone, BoltSpec.builder(RangedFidelity.STYLE_BONE_BOLT)
          .damage(damage)
          .trail(Id.adapt("bone_shard"))
          .build());
    }
    cue(player.eyeLocation(), FxCue.of(RangedPairCues.MARROW_LOOSE), FxPriority.TRAIL, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.WHITE_ASH, 6, 0.2D));
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    PlayerRef player = BONES.has(e.damager()) ? ArrowShots.archer(e, ShotFilter.ANY) : null;
    if (player == null || !(e.entity() instanceof LivingRef target) || getActiveLevel(player) <= 0) {
      return;
    }
    BONES.remove(e.damager());
    fire(player, target, target.location(), Mutations.farmed(player, target), e);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    loosed.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    EntityDamageByEntityEvent e = context(EntityDamageByEntityEvent.class);
    if (e == null || !(use.target() instanceof LivingRef target)) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    double drain = byLevel(getConfig().drainByLevel, use.level());
    e.setDamage(e.damage() + drain);
    player.regainHealth(drain, EntityRegainHealthEvent.Reason.MAGIC);
    cue(target, new FxCue(RangedPairCues.MARROW_ARROWS, FxArgs.builder().entity("drinker", player.uuid()).build()), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> emitter.burst(Particles.DAMAGE_INDICATOR, 4, 0.3D));
    return Outcome.INSTANT;
  }

  private static boolean hasAmmo(PlayerInventoryRef inventory) {
    for (Id type : AMMO) {
      if (inventory.contains(type, 1) || ArrowShots.holds(inventory.offHand(), type)) {
        return true;
      }
    }
    return false;
  }

  @ConfigDescription("With no arrows left, the bow fires bones that drain health from what they hit.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = ShotFilter.LAUNCHERS_DOC, impact = ShotFilter.LAUNCHERS_IMPACT)
    List<String> launchers = new ArrayList<>(ShotFilter.BOW);
    @ConfigDoc(value = "Health a bone hit drains from the target to you at levels 1, 2 and 3.", impact = "Higher values heal you more.")
    double[] drainByLevel = {1D, 1.5D, 2.5D};
    @ConfigDoc(value = "Share of an arrow's damage a bone deals at levels 1, 2 and 3.", impact = "Higher values make bones hit harder.")
    double[] damageShareByLevel = {0.7D, 0.85D, 1D};
    @ConfigDoc(value = "Base damage of an arrow that bones are measured against.", impact = "Higher values make bones hit harder.")
    double arrowDamage = 2D;
    @ConfigDoc(value = "Speed a bone leaves the bow at, in blocks per tick.", impact = "Higher values send bones farther and harder.")
    double boneSpeed = 2.4D;
    @ConfigDoc(value = "Least ticks between two bones.", impact = "Lower values let you fire bones faster.")
    int looseIntervalTicks = 20;
  }
}
