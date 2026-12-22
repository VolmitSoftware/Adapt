package art.arcane.adapt.content.mutation.pairs.unarmed;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.DisplayRig;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Mutations;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirror;
import art.arcane.adapt.content.adaptation.blocking.BlockingMirrorBlock;
import art.arcane.adapt.content.adaptation.blocking.BlockingShields;
import art.arcane.adapt.content.adaptation.blocking.upgraded.MirrorGuard;
import art.arcane.adapt.content.adaptation.ranged.RangedProjectiles;
import art.arcane.adapt.content.adaptation.unarmed.UnarmedFx;
import art.arcane.adapt.content.skill.BlockingDeclarations;
import art.arcane.adapt.content.skill.UnarmedDeclarations;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EquipmentSlot;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.entity.display.Billboard;
import art.arcane.adapt.platform.entity.display.ItemDisplayRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Quat;
import art.arcane.adapt.platform.value.Transform;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Unarmed leading Blocking, second ability: the clap turns every shot in front of the player back at whoever fired
 * it, and mobs in front lose their bows for a while. A turned shot is the player's, hits for Mirror Guard's share of
 * its damage and locks the shield of a player it strikes.
 */
public final class TurningPalm extends ClapAbility<TurningPalm.Config> {
  private static final DataKey<Double> FACTOR = DataKey.adapt("turning-palm-factor", DataCodecs.DOUBLE);
  private static final DataKey<Integer> LOCK_TICKS = DataKey.adapt("turning-palm-lock", DataCodecs.INT);
  private static final double FLING_ASIDE = 0.6D;
  /** Height above the ground a knocked-away bow lies at. */
  private static final double REST_LIFT = 0.03D;
  /** Share of a mob's height its bow hand is at, and blocks to its side. */
  private static final double HAND_HEIGHT = 0.65D;
  private static final double HAND_SIDE = 0.3D;
  /** Share of a shooter's height the turned shot aims at. */
  private static final double AIM_HEIGHT = 0.6D;
  /** Ticks a knocked bow takes to land, and to fly home before it is given back. */
  static final int FLIGHT_TICKS = 8;
  static final int RETURN_TICKS = 5;
  private static final double FLIGHT_LIFT = 0.4D;
  private static final double ITEM_SCALE = 0.6D;
  /** Ticks past the guard-down window after which an entry whose give-back task never ran no longer counts. */
  private static final long LATE_TICKS = 20L;
  private static final double TICKS_PER_SECOND = 20D;
  private final Map<UUID, Taken> taken = new ConcurrentHashMap<>();

  public TurningPalm(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("shield"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(getConfig().reflectShareWithoutMirror, 0), 1);
    statLore(v, Format.duration(byLevel(getConfig().guardDownSecondsByLevel, level) * 1000D, 1), 2);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    int level = use.level();
    double share = mirrorShare(player);
    List<ProjectileRef> turned = new ArrayList<>();
    for (ProjectileRef shot : shotsInCone(player)) {
      if (turn(player, shot, level, share)) {
        turned.add(shot);
      }
    }
    int ticks = (int) Math.round(byLevel(getConfig().guardDownSecondsByLevel, level) * TICKS_PER_SECOND);
    for (LivingRef living : inCone(player)) {
      if (!(living instanceof PlayerRef)) {
        disarm(player, living, ticks);
      }
    }
    release(player, 0D);
    HudStatus.cooldown(player, this, cooldownMillis(level));
    UnarmedFx.cue(this, player, UnarmedDeclarations.cue("turning_palm"), FxArgs.builder()
        .vector("direction", player.location().direction()).number("reach", getConfig().range)
        .integer("turned", turned.size()).build(), player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 4, 0.4D, 0.2D, 0.4D, 0.1D, 0.05D)
        .chord(Sounds.ITEM_SHIELD_BLOCK, 0.9F, 1.1F, Sounds.ENTITY_PLAYER_ATTACK_KNOCKBACK, 0.6F, 1.2F));
    return Outcome.INSTANT;
  }

  /** Mirror Guard's damage share at the player's level in it, else the share the clap carries on its own. */
  private double mirrorShare(PlayerRef player) {
    MirrorGuard guard = owned(MirrorGuard.ID, MirrorGuard.class);
    int level = guard == null || !guard.isEnabled() ? 0 : guard.getActiveLevel(player);
    return level > 0 ? guard.getReflectShare(level) : getConfig().reflectShareWithoutMirror;
  }

  /** Shots in flight inside the clap's cone that may still be turned, nearest first. */
  private List<ProjectileRef> shotsInCone(PlayerRef player) {
    Config c = getConfig();
    Vec3 eye = player.eyeLocation().position();
    Vec3 look = player.eyeLocation().direction().normalize();
    List<ProjectileRef> shots = new ArrayList<>();
    for (EntityRef near : player.nearbyEntities(c.range, c.range, c.range)) {
      if (!(near instanceof ProjectileRef shot) || !shot.isValid() || shot.isInBlock() || turnedAlready(shot)) {
        continue;
      }
      Vec3 to = shot.location().position().subtract(eye);
      double distance = to.length();
      if (distance <= c.range && (distance < 1.0E-6D || to.multiply(1D / distance).dot(look) >= c.coneDot)) {
        shots.add(shot);
      }
    }
    shots.sort((ProjectileRef a, ProjectileRef b) -> Double.compare(a.location().position().distanceSquared(eye),
        b.location().position().distanceSquared(eye)));
    return shots;
  }

  private static boolean turnedAlready(ProjectileRef shot) {
    return shot.data().hasAny(FACTOR.id()) || BlockingMirror.reflected(shot);
  }

  /**
   * Sends {@code shot} back toward its shooter at its own speed as the player's own. A player's thrown trident is
   * left alone so its Loyalty return stays theirs. False when the shot is not turned.
   */
  private boolean turn(PlayerRef player, ProjectileRef shot, int level, double share) {
    EntityRef shooter = shot.shooter();
    boolean fromPlayer = shooter instanceof PlayerRef;
    if (shooter != null && (shooter.uuid().equals(player.uuid()) || shooter instanceof LivingRef victim
        && !canDamageTarget(player, victim))) {
      return false;
    }
    if (fromPlayer && RangedProjectiles.TRIDENT.equals(shot.type())) {
      return false;
    }
    Vec3 heading = heading(shot, shooter);
    shot.deflect(heading, player);
    shot.data().set(FACTOR, fromPlayer ? share * getConfig().playerShotShare : share);
    shot.data().set(LOCK_TICKS, (int) Math.round(byLevel(getConfig().playerShieldLockSecondsByLevel, level)
        * TICKS_PER_SECOND));
    BlockingMirrorBlock.reflectTrail(this, shot, player);
    return true;
  }

  /** Toward the shooter when it is loaded, else straight back along the shot's own path. */
  private static Vec3 heading(ProjectileRef shot, @Nullable EntityRef shooter) {
    Vec3 from = shot.location().position();
    if (shooter instanceof LivingRef living && living.isValid()) {
      Vec3 aim = living.location().position().add(0D, living.height() * AIM_HEIGHT, 0D).subtract(from);
      if (aim.lengthSquared() > 1.0E-6D) {
        return aim.normalize();
      }
    }
    Vec3 back = shot.velocity().multiply(-1D);
    return back.lengthSquared() > 1.0E-6D ? back.normalize() : new Vec3(0D, 0D, 1D);
  }

  /** A turned shot hits for the share it carries, and locks the shield of a player it strikes. */
  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || !(e.damager() instanceof ProjectileRef shot) || !shot.data().hasAny(FACTOR.id())
        || !(shot.shooter() instanceof PlayerRef owner)) {
      return;
    }
    if (e.entity().uuid().equals(owner.uuid()) || !canDamageTarget(owner, e.entity())) {
      e.setCancelled(true);
      return;
    }
    e.setDamage(e.damage() * shot.data().getOrDefault(FACTOR, 1D));
    if (e.entity() instanceof PlayerRef struck) {
      int ticks = shot.data().getOrDefault(LOCK_TICKS, 0);
      struck.setCooldown(BlockingShields.SHIELD, Math.max(struck.cooldownTicks(BlockingShields.SHIELD), ticks));
      struck.stopUsingItem();
      FxAttach seam = cracked(owner, struck, ticks);
      AdaptApi.scheduler().runEntity(struck, seam::end, ticks, seam::end);
    }
  }

  /** Takes a held bow or crossbow out of a mob's hand and puts it back in the same slot after {@code ticks}. */
  private void disarm(PlayerRef player, LivingRef mob, int ticks) {
    EquipmentSlot slot = rangedSlot(mob);
    long tick = AdaptApi.clock().tick();
    taken.values().removeIf((Taken held) -> tick > held.expiresAtTick());
    if (slot == null || Minions.isMinion(mob) || taken.containsKey(mob.uuid())) {
      return;
    }
    ItemRef item = mob.equipment(slot).copy();
    float dropChance = mob.equipmentDropChance(slot);
    mob.stopUsingItem();
    mob.setEquipment(slot, AdaptApi.platform().host().items().empty());
    Vec3 look = UnarmedKit.flatLook(player);
    Loc hand = hand(mob, look);
    Loc rest = mob.location().add(-look.z() * FLING_ASIDE, REST_LIFT, look.x() * FLING_ASIDE);
    String kind = item.type().path().equals("crossbow") ? "crossbow" : "bow";
    UnarmedFx.cue(this, mob, UnarmedDeclarations.cue("guard_break"), FxArgs.builder().text("kind", kind)
            .number("height", mob.height()).vector("rest", rest.position()).build(), player,
        (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, rest.x() - mob.location().x(), REST_LIFT,
            rest.z() - mob.location().z(), 0.1D, 0.05D));
    Fx.cue(this, mob.location().add(0D, 1.0D, 0D), new FxCue(BlockingDeclarations.CUE_STAGGER, FxArgs.builder()
            .vector("direction", mob.location().position().subtract(player.location().position())).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx.burst(Particles.CRIT, 6, 0.3D)
            .chord(Sounds.ITEM_SHIELD_BLOCK, 1.0F, 0.7F, Sounds.BLOCK_ANVIL_LAND, 0.35F, 1.5F));
    Flung flung = fling(player, item, hand, rest, ticks);
    taken.put(mob.uuid(), new Taken(player, slot, item, dropChance, tick + ticks + LATE_TICKS, flung, null));
    if (flung != null) {
      AdaptApi.scheduler().runEntity(mob, () -> flyHome(mob, flung), Math.max(1, ticks - RETURN_TICKS));
    }
    AdaptApi.scheduler().runEntity(mob, () -> giveBack(mob), ticks);
  }

  /** Where a mob holds a bow: {@link #HAND_HEIGHT} of its height up, a little to its right of the clap. */
  private static Loc hand(LivingRef guard, Vec3 look) {
    return guard.location().add(look.z() * HAND_SIDE, guard.height() * HAND_HEIGHT, -look.x() * HAND_SIDE);
  }

  /**
   * The taken bow or crossbow as an item display every viewer sees: knocked from {@code hand} up and over onto the
   * ground at {@code rest} with one turn, lying flat there until it flies home.
   */
  private @Nullable Flung fling(PlayerRef player, ItemRef item, Loc hand, Loc rest, int ticks) {
    DisplayRig rig = DisplayRig.open(this, hand, 48D, ticks + FLIGHT_TICKS, FxKind.AESTHETIC, player,
        (PlayerRef viewer) -> true);
    if (rig == null) {
      return null;
    }
    Vec3 to = rest.position().subtract(hand.position());
    ItemDisplayRef shown = rig.item(item, flight(to, 0D), Billboard.FIXED, null);
    if (shown == null) {
      rig.close();
      return null;
    }
    rig.reveal();
    for (int step = 2; step <= FLIGHT_TICKS; step += 2) {
      double t = step / (double) FLIGHT_TICKS;
      rig.later(step - 1, () -> rig.pose(shown, flight(to, t), 2));
    }
    return new Flung(rig, shown, rest);
  }

  /** The flight pose a share {@code t} of the way to {@code to}: an arc up {@link #FLIGHT_LIFT}, one turn, laid flat. */
  static Transform flight(Vec3 to, double t) {
    Vec3 at = to.multiply(t).add(0D, Math.sin(Math.PI * t) * FLIGHT_LIFT, 0D);
    Quat turn = Quat.axisAngle(0F, 1F, 0F, (float) (t * Math.PI * 2D));
    Quat lay = Quat.axisAngle(1F, 0F, 0F, (float) (t * Math.PI / 2D));
    return new Transform(at, DisplayRig.multiply(turn, lay), new Vec3(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE), Quat.IDENTITY);
  }

  /** The taken item lifts off the ground and flies back to the mob's hand, arriving as the guard comes back. */
  private void flyHome(LivingRef guard, Flung flung) {
    if (flung.rig().closed() || !guard.isValid() || guard.isDead()) {
      return;
    }
    Taken held = taken.get(guard.uuid());
    PlayerRef cause = held == null ? null : held.player();
    Fx.cue(this, flung.rest(), FxCue.of(UnarmedDeclarations.cue("guard_return")), FxPriority.COMBAT, FxKind.AESTHETIC,
        cause, (FxEmitter fx) -> fx.particle(Particles.CRIT, 2, 0D, 0D, 0D, 0.1D, 0.05D));
    Vec3 home = hand(guard, cause == null ? new Vec3(0D, 0D, 1D) : UnarmedKit.flatLook(cause)).position()
        .subtract(flung.rig().anchor().position());
    flung.rig().pose(flung.part(), new Transform(home, Quat.IDENTITY, new Vec3(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE),
        Quat.IDENTITY), RETURN_TICKS);
  }

  private void giveBack(LivingRef guard) {
    Taken held = taken.remove(guard.uuid());
    if (held == null) {
      return;
    }
    held.close();
    if (!guard.isValid() || guard.isDead()) {
      return;
    }
    ItemRef now = guard.equipment(held.slot());
    if (now == null || now.isEmpty()) {
      guard.setEquipment(held.slot(), held.item());
      guard.setEquipmentDropChance(held.slot(), held.dropChance());
    }
  }

  /** A shield cracking: the crack seam stays on its face for the lock, shown to viewers whose client draws it. */
  private FxAttach cracked(PlayerRef owner, LivingRef guard, int ticks) {
    UnarmedFx.cue(this, guard, UnarmedDeclarations.cue("guard_break"), FxArgs.builder().text("kind", "shield").build(),
        owner, (FxEmitter fx) -> fx.sound(Sounds.ITEM_SHIELD_BREAK, 0.9F, 0.8F));
    return Fx.attachForClients(this, guard, new FxCue(UnarmedDeclarations.cue("guard_down"), FxArgs.builder()
        .integer("ticks", ticks).build()), FxKind.AESTHETIC, owner);
  }

  /** A mob that dies while its bow is held drops it at its own drop chance, never when farmed. */
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDeathEvent e) {
    Taken held = taken.remove(e.entity().uuid());
    if (held != null) {
      held.close();
    }
    if (held != null && !Mutations.farmed(held.player(), e.entity())
        && ThreadLocalRandom.current().nextFloat() < held.dropChance()) {
      e.drops().add(held.item());
    }
  }

  /** The hand slot holding a bow or crossbow, main hand first. */
  private static @Nullable EquipmentSlot rangedSlot(LivingRef mob) {
    for (EquipmentSlot slot : List.of(EquipmentSlot.MAIN_HAND, EquipmentSlot.OFF_HAND)) {
      ItemRef held = mob.equipment(slot);
      if (held != null && !held.isEmpty() && ItemKinds.isRanged(held)) {
        return slot;
      }
    }
    return null;
  }

  /**
   * A bow held out of a mob's hand: who clapped it, where it goes back, the mob's own drop chance for it, and the
   * tick after which it is forgotten, since a mob that unloads mid-window drops its give-back task.
   */
  private record Taken(PlayerRef player, EquipmentSlot slot, ItemRef item, float dropChance, long expiresAtTick,
                       @Nullable Flung flung, @Nullable FxAttach seam) {
    void close() {
      if (flung != null) {
        flung.rig().close();
      }
      if (seam != null) {
        seam.end();
      }
    }
  }

  /** A taken bow's item display, and where it lies until it flies home. */
  private record Flung(DisplayRig rig, ItemDisplayRef part, Loc rest) {
  }

  @ConfigDescription("The clap turns every shot in front of you back at its shooter as yours, and mobs in front lose their bows.")
  public static class Config extends ClapAbility.Config {
    @ConfigDoc(value = "Share of a turned shot's damage when you do not have Mirror Guard.", impact = "Higher values make turned shots hit harder.")
    double reflectShareWithoutMirror = 1D;
    @ConfigDoc(value = "Extra share applied to a shot a player fired, on top of the damage share.", impact = "Lower values make turned player shots weaker.")
    double playerShotShare = 0.5D;
    @ConfigDoc(value = "Seconds a mob's bow stays out of its hand at levels 1, 2 and 3.", impact = "Higher values keep archers unarmed longer.")
    double[] guardDownSecondsByLevel = {3D, 4D, 5D};
    @ConfigDoc(value = "Seconds a player's shield is locked after a turned shot strikes them at levels 1, 2 and 3.", impact = "Higher values keep shields down longer.")
    double[] playerShieldLockSecondsByLevel = {1D, 1.5D, 2D};

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 6_000L, 4_000L};
    }
  }
}
