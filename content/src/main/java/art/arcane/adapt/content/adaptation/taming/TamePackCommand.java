package art.arcane.adapt.content.adaptation.taming;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.Minions;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.Cooldowns;
import art.arcane.adapt.api.hud.HudGlyph;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.integration.Integrations;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.viewer.ViewerGlowPort;
import art.arcane.adapt.content.adaptation.GlowLayers;
import art.arcane.adapt.platform.entity.AnimalOps;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.GameMode;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;
import art.arcane.adapt.platform.viewer.GlowColor;
import art.arcane.adapt.platform.world.RayHit;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntFunction;

/**
 * The bone command: nearby combat pets drop what they are doing and focus a marked target with a timed strength and
 * speed buff, while the owner sees the target glow.
 */
public final class TamePackCommand {
  public static final Id BONE = Id.minecraft("bone");
  private static final int HARD_MAX_PETS = 24;
  private static final double LEAP_LIFT = 0.45D;
  private static final int FOCUS_REFRESH_TICKS = 10;
  private static final Set<Id> COMBAT_PETS = Set.of(Id.minecraft("wolf"), Id.minecraft("cat"), Id.minecraft("llama"),
      Id.minecraft("trader_llama"));
  private static final List<SendListener> SEND_LISTENERS = new CopyOnWriteArrayList<>();

  private final Adaptation<?> owner;
  private final Cooldowns commandCd;
  private final SendListener onCommand;
  private final Map<UUID, FocusState> activeFocuses = new ConcurrentHashMap<>();
  private final Map<UUID, GlowState> targetGlows = new ConcurrentHashMap<>();
  private final AtomicLong commandSequence = new AtomicLong();
  private final AtomicBoolean closed = new AtomicBoolean(false);

  /** {@code onCommand} runs on the commander's thread after every successful command, before the shared listeners. */
  public TamePackCommand(Adaptation<?> owner, Cooldowns commandCd, SendListener onCommand) {
    this.owner = owner;
    this.commandCd = commandCd;
    this.onCommand = onCommand;
  }

  /** A successful send: the target already passed the eligibility rules and the owner's TARGETS preference. */
  @FunctionalInterface
  public interface SendListener {
    void sent(PlayerRef owner, LivingRef target, List<MobRef> pets, boolean sneaking);
  }

  /** Hears every successful send of every pack command, One Mind's whistle and Alpha's Command alike. */
  public static Subscription onSend(SendListener listener) {
    SEND_LISTENERS.add(listener);
    return () -> SEND_LISTENERS.remove(listener);
  }

  /**
   * {@code spendsBone}: the command needs and spends a bone from the main hand. {@code leap}: speed in blocks per tick
   * each pet jumps at the target with, 0 for none.
   */
  public record Tuning(double range, int focusTicks, int amplifier, long cooldownMillis, int petLimit, boolean spendsBone,
                       double leap) {
  }

  /** How a command ended; anything but {@link #COMMANDED} lets the gesture pass through. */
  public enum Result {
    COMMANDED(null),
    PASSED(null),
    NO_BONES("adapt.taming.alphas_command.bones"),
    NO_PET("adapt.taming.alphas_command.no_pet");

    private final @Nullable String reason;

    Result(@Nullable String reason) {
      this.reason = reason;
    }

    /** Tells the player on the action bar what stopped the command, when it is something they can change. */
    public void explain(PlayerRef p) {
      if (reason != null) {
        HudStatus.show(p, Text.key(reason).resolve(p));
      }
    }
  }

  /** Sends the pets at {@code target}. */
  public Result command(PlayerRef p, LivingRef target, IntFunction<Tuning> tuningForLevel) {
    List<MobRef> sent = new ArrayList<>();
    return command(p, target, tuningForLevel, sent);
  }

  /** Like {@link #command(PlayerRef, LivingRef, IntFunction)}, collecting the pets sent into {@code sent}. */
  Result command(PlayerRef p, LivingRef target, IntFunction<Tuning> tuningForLevel, List<MobRef> sent) {
    if (closed.get() || !isEligibleTarget(p, target) || !owner.preference(p, TamingPreferences.TARGETS).accepts(target)) {
      return Result.PASSED;
    }

    int level = owner.getActiveLevel(p);
    if (level <= 0) {
      return Result.PASSED;
    }

    Tuning tuning = tuningForLevel.apply(level);
    if (tuning.spendsBone() && !owner.preference(p, TamingPreferences.BONES).permits(p.inventory().mainHand().amount(), 1)) {
      return Result.NO_BONES;
    }
    UUID playerId = p.uuid();
    if (!commandCd.isReady(playerId, tuning.cooldownMillis())) {
      return Result.PASSED;
    }

    List<MobRef> pets = collectPets(p, tuning.range(), target, tuning.petLimit());
    if (pets.isEmpty()) {
      return Result.NO_PET;
    }

    int focusTicks = tuning.focusTicks();
    int amplifier = Math.max(0, tuning.amplifier());
    long generation = commandSequence.incrementAndGet();
    for (MobRef pet : pets) {
      if (AdaptApi.scheduler().runEntity(pet, () -> focusPet(pet, p, playerId, target, focusTicks, amplifier, generation, tuning.leap()))) {
        sent.add(pet);
      }
    }
    if (sent.isEmpty()) {
      return Result.PASSED;
    }

    if (tuning.cooldownMillis() > 0L) {
      commandCd.mark(playerId, tuning.cooldownMillis());
    }
    HudStatus.duration(playerId, owner, System.currentTimeMillis(), focusTicks * 50L);
    if (tuning.spendsBone()) {
      consumeOneBone(p);
    }
    showTargetGlow(p, target, focusTicks, generation);
    TamingAlphasCommand.pingFx(owner, p, target);
    Loc origin = p.location().add(0, 1, 0);
    TamingAlphasCommand.commandFx(owner, p, origin);
    List<MobRef> heard = List.copyOf(sent);
    boolean sneaking = p.isSneaking();
    onCommand.sent(p, target, heard, sneaking);
    for (SendListener listener : SEND_LISTENERS) {
      listener.sent(p, target, heard, sneaking);
    }
    TamingPackCommand.fire(p, target);
    return Result.COMMANDED;
  }

  /** The living entity the player is looking at within {@code range}, never the player's own pet. */
  public LivingRef aim(PlayerRef p, double range) {
    Loc eye = p.eyeLocation();
    RayHit hit = p.world().rayTrace(
        eye.position(),
        eye.direction(),
        range,
        false,
        0.6D,
        entity -> entity instanceof LivingRef living
            && !living.uuid().equals(p.uuid())
            && !living.has(EntityTrait.ARMOR_STAND)
            && living.isValid()
            && !living.isDead()
            && !isOwnPet(p, living)
    );
    return hit != null && hit.entity() instanceof LivingRef target ? target : null;
  }

  /** The owners whose commanded pets still focus {@code targetId}: whose mark it is. */
  public Set<PlayerRef> commanders(UUID targetId) {
    Map<UUID, PlayerRef> commanders = new LinkedHashMap<>();
    for (FocusState focus : activeFocuses.values()) {
      if (focus.target().uuid().equals(targetId)) {
        commanders.putIfAbsent(focus.ownerId(), focus.owner());
      }
    }
    return Set.copyOf(commanders.values());
  }

  /** The target the owner's pets focus for the latest live command, or null. */
  @Nullable LivingRef markedBy(UUID ownerId) {
    FocusState latest = null;
    for (FocusState focus : activeFocuses.values()) {
      if (focus.ownerId().equals(ownerId) && (latest == null || focus.generation() > latest.generation())) {
        latest = focus;
      }
    }
    LivingRef target = latest == null ? null : latest.target();
    return target != null && target.isValid() && !target.isDead() ? target : null;
  }

  /** Drops the player's target glow and releases every pet focusing for them. */
  public void clear(PlayerRef p) {
    clearTargetGlow(p);
    clearOwnerFocuses(p.uuid());
  }

  /** Releases every glow and focus; returns false when it was already closed. */
  public boolean close() {
    if (!closed.compareAndSet(false, true)) {
      return false;
    }

    List<GlowState> glows = new ArrayList<>(targetGlows.values());
    targetGlows.clear();
    for (GlowState glow : glows) {
      PlayerRef viewer = glow.viewer();
      if (viewer.isOnline()) {
        AdaptApi.scheduler().runEntity(viewer, () -> unsetGlowOwned(viewer, glow));
      }
    }
    ViewerGlowPort.current().clearLayer(GlowLayers.TAMING_ALPHAS_COMMAND);

    List<FocusState> focuses = new ArrayList<>(activeFocuses.values());
    activeFocuses.clear();
    for (FocusState focus : focuses) {
      AdaptApi.scheduler().runEntity(focus.pet(), () -> clearFocusOwned(focus));
    }
    return true;
  }

  private boolean isEligibleTarget(PlayerRef p, LivingRef target) {
    if (target.uuid().equals(p.uuid()) || target.has(EntityTrait.ARMOR_STAND) || !target.isValid() || target.isDead()
        || isOwnPet(p, target)) {
      return false;
    }
    if (target instanceof PlayerRef player && !AdaptApi.platform().viewers().canSee(p, player)) {
      return false;
    }
    return owner.canDamageTarget(p, target);
  }

  private List<MobRef> collectPets(PlayerRef player, double range, LivingRef target, int limit) {
    UUID ownerId = player.uuid();
    List<MobRef> pets = new ArrayList<>(limit);
    for (EntityRef entity : player.nearbyEntities(range, range, range)) {
      if (entity.uuid().equals(target.uuid())) {
        continue;
      }
      if (entity instanceof MobRef mob && isCombatCapableTameable(mob)
          && owner.preference(player, TamingPreferences.PETS).accepts(mob.type()) && animals().isTamed(mob) && mob.isValid() && !mob.isDead() && isOwnedBy(mob, ownerId)) {
        pets.add(mob);
        if (pets.size() >= limit) {
          break;
        }
      }
    }
    return pets;
  }

  private void focusPet(MobRef pet, PlayerRef player, UUID ownerId, LivingRef target, int focusTicks, int amplifier,
                        long generation, double leap) {
    if (!pet.isValid() || pet.isDead() || !pet.has(EntityTrait.TAMEABLE) || !animals().isTamed(pet)
        || !isOwnedBy(pet, ownerId)) {
      return;
    }

    UUID petId = pet.uuid();
    FocusState previous = activeFocuses.get(petId);
    boolean restoreSitting = previous != null
        ? previous.restoreSitting()
        : animals().isSitting(pet);
    FocusState focus = new FocusState(petId, pet, player, ownerId, target, generation, restoreSitting);
    activeFocuses.put(petId, focus);
    if (animals().isSitting(pet)) {
      animals().setSitting(pet, false);
    }
    pet.setTarget(target);
    if (leap(pet, target, leap)) {
      TamePets.leapt(pet, player);
    }
    applyFocusBuffs(pet, focusTicks, amplifier);
    TamingAlphasCommand.focusFx(owner, player, pet);
    scheduleFocusRefresh(focus, focusTicks);
  }

  /** Throws the pet at the target in one jump; false when it did not jump. */
  private static boolean leap(MobRef pet, LivingRef target, double speed) {
    Vec3 toward = target.location().position().subtract(pet.location().position()).withY(0D);
    if (speed <= 0D || toward.lengthSquared() < 1D || !pet.location().sameWorld(target.location())) {
      return false;
    }
    Vec3 jump = toward.normalize().multiply(Math.min(speed, toward.length() * 0.2D));
    pet.setVelocity(new Vec3(jump.x(), LEAP_LIFT, jump.z()));
    pet.setFallDistance(0);
    return true;
  }

  private void applyFocusBuffs(MobRef pet, int focusTicks, int amplifier) {
    if (focusTicks <= 0) {
      return;
    }
    AdaptAttributeService service = AdaptAttributeService.get();
    service.applyTimed(pet, owner.getId().toString(), "damage", Attributes.ATTACK_DAMAGE, focusDamageBonus(amplifier),
        AttributeOperation.ADD_VALUE, focusTicks);
    service.applyTimed(pet, owner.getId().toString(), "speed", Attributes.MOVEMENT_SPEED, focusSpeedScalar(amplifier),
        AttributeOperation.ADD_MULTIPLIED_TOTAL, focusTicks);
  }

  private void scheduleFocusRefresh(FocusState focus, int remainingTicks) {
    int delay = Math.min(FOCUS_REFRESH_TICKS, remainingTicks);
    if (delay <= 0 || !AdaptApi.scheduler().runEntity(focus.pet(), () -> refreshFocusOwned(focus, remainingTicks - delay), delay)) {
      if (activeFocuses.remove(focus.petId(), focus)) {
        clearFocusOwned(focus);
      }
    }
  }

  private void refreshFocusOwned(FocusState focus, int remainingTicks) {
    if (!isCurrentFocus(focus)) {
      return;
    }
    if (closed.get() || remainingTicks <= 0 || !isPetFocusValid(focus)) {
      stopFocusOwned(focus);
      return;
    }

    if (!AdaptApi.scheduler().runEntity(focus.target(), () -> validateFocusTargetOwned(focus, remainingTicks))) {
      stopFocusOwned(focus);
    }
  }

  private void validateFocusTargetOwned(FocusState focus, int remainingTicks) {
    LivingRef target = focus.target();
    if (!isCurrentFocus(focus)) {
      return;
    }
    if (!target.isValid() || target.isDead()) {
      stopFocusFromForeignThread(focus);
      return;
    }
    TargetPolicySnapshot snapshot = new TargetPolicySnapshot(
        target.location(),
        target instanceof PlayerRef,
        isProtectedFocusTarget(target, focus.ownerId())
    );
    if (!AdaptApi.scheduler().runEntity(focus.owner(), () -> validateFocusPolicyOwned(focus, remainingTicks, snapshot))) {
      activeFocuses.remove(focus.petId(), focus);
    }
  }

  private void validateFocusPolicyOwned(FocusState focus, int remainingTicks, TargetPolicySnapshot snapshot) {
    PlayerRef player = focus.owner();
    if (!isCurrentFocus(focus) || closed.get() || !player.isOnline()
        || !player.uuid().equals(focus.ownerId()) || owner.getActiveLevel(player) <= 0
        || snapshot.protectedFriendly() || !canAffectFocusTarget(player, snapshot)) {
      stopFocusFromForeignThread(focus);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(focus.pet(), () -> applyFocusRefreshOwned(focus, remainingTicks))) {
      activeFocuses.remove(focus.petId(), focus);
    }
  }

  private boolean canAffectFocusTarget(PlayerRef player, TargetPolicySnapshot snapshot) {
    if (snapshot.location().world() == null || !player.world().equals(snapshot.location().world())) {
      return false;
    }
    return snapshot.player()
        ? owner.canPVP(player, snapshot.location())
        : owner.canPVE(player, snapshot.location());
  }

  private boolean isProtectedFocusTarget(LivingRef target, UUID ownerId) {
    if (target.isInvulnerable() || Integrations.marked(target, "NPC")
        || Minions.isMinion(target)) {
      return true;
    }
    if (target.has(EntityTrait.TAMEABLE) && animals().isTamed(target)) {
      return isOwnedBy(target, ownerId);
    }
    return false;
  }

  private void applyFocusRefreshOwned(FocusState focus, int remainingTicks) {
    MobRef pet = focus.pet();
    if (!isCurrentFocus(focus) || closed.get() || !isPetFocusValid(focus)) {
      stopFocusOwned(focus);
      return;
    }
    if (animals().isSitting(pet)) {
      animals().setSitting(pet, false);
    }
    if (!isTargeting(pet, focus.target())) {
      pet.setTarget(focus.target());
    }
    scheduleFocusRefresh(focus, remainingTicks);
  }

  private boolean isPetFocusValid(FocusState focus) {
    MobRef pet = focus.pet();
    if (!pet.isValid() || pet.isDead() || !pet.has(EntityTrait.TAMEABLE) || !animals().isTamed(pet)) {
      return false;
    }
    return isOwnedBy(pet, focus.ownerId());
  }

  private static boolean isTargeting(MobRef pet, LivingRef target) {
    LivingRef current = pet.target();
    return current != null && current.uuid().equals(target.uuid());
  }

  private boolean isCurrentFocus(FocusState focus) {
    FocusState current = activeFocuses.get(focus.petId());
    return current != null && current.generation() == focus.generation();
  }

  private void stopFocusOwned(FocusState focus) {
    if (activeFocuses.remove(focus.petId(), focus)) {
      clearFocusOwned(focus);
    }
  }

  private void stopFocusFromForeignThread(FocusState focus) {
    if (!AdaptApi.scheduler().runEntity(focus.pet(), () -> stopFocusOwned(focus))) {
      activeFocuses.remove(focus.petId(), focus);
    }
  }

  private void clearFocusOwned(FocusState focus) {
    MobRef pet = focus.pet();
    AdaptAttributeService.get().removeAll(pet, owner.getId().toString());
    if (isTargeting(pet, focus.target())) {
      pet.setTarget(null);
    }
    if (focus.restoreSitting()) {
      animals().setSitting(pet, true);
    }
  }

  private void clearOwnerFocuses(UUID ownerId) {
    HudStatus.clear(ownerId, owner, HudGlyph.DURATION);
    for (FocusState focus : new ArrayList<>(activeFocuses.values())) {
      if (focus.ownerId().equals(ownerId) && activeFocuses.remove(focus.petId(), focus)) {
        AdaptApi.scheduler().runEntity(focus.pet(), () -> clearFocusOwned(focus));
      }
    }
  }

  private void consumeOneBone(PlayerRef p) {
    ItemRef bone = p.inventory().mainHand();
    if (!BONE.equals(bone.type()) || bone.amount() <= 0) {
      return;
    }

    int remaining = boneAmountAfterSuccessfulCommand(p.gameMode(), bone.amount());
    if (remaining == bone.amount()) {
      return;
    }
    if (remaining <= 0) {
      p.inventory().setMainHand(AdaptApi.platform().host().items().empty());
      return;
    }
    bone.setAmount(remaining);
    p.inventory().setMainHand(bone);
  }

  private void showTargetGlow(PlayerRef viewer, LivingRef target, int focusTicks, long generation) {
    ViewerGlowPort glowCoordinator = ViewerGlowPort.current();
    if (glowCoordinator == null || !glowCoordinator.isAvailable()) {
      return;
    }

    UUID viewerId = viewer.uuid();
    GlowState glow = new GlowState(viewer, target.uuid(), target.entityId(), generation);
    GlowState previous = targetGlows.put(viewerId, glow);
    if (previous != null
        && (!previous.targetId().equals(glow.targetId())
        || previous.runtimeEntityId() != glow.runtimeEntityId())) {
      unsetGlowOwned(viewer, previous);
    }

    if (!glowCoordinator.set(
        GlowLayers.TAMING_ALPHAS_COMMAND,
        target,
        viewer,
        GlowColor.RED
    )) {
      targetGlows.remove(viewerId, glow);
      return;
    }
    if (!AdaptApi.scheduler().runEntity(viewer, () -> expireTargetGlowOwned(viewer, glow), focusTicks)) {
      expireTargetGlowOwned(viewer, glow);
    }
  }

  private void expireTargetGlowOwned(PlayerRef viewer, GlowState glow) {
    UUID viewerId = viewer.uuid();
    GlowState current = targetGlows.get(viewerId);
    if (current != null && current.generation() == glow.generation() && targetGlows.remove(viewerId, current)) {
      unsetGlowOwned(viewer, current);
    }
  }

  private void clearTargetGlow(PlayerRef viewer) {
    GlowState glow = targetGlows.remove(viewer.uuid());
    if (glow != null) {
      unsetGlowOwned(viewer, glow);
    }
  }

  private void unsetGlowOwned(PlayerRef viewer, GlowState glow) {
    ViewerGlowPort glowCoordinator = ViewerGlowPort.current();
    if (glowCoordinator == null) {
      return;
    }
    glowCoordinator.unset(
        GlowLayers.TAMING_ALPHAS_COMMAND,
        glow.targetId(),
        glow.runtimeEntityId(),
        viewer
    );
  }

  private static boolean isOwnPet(PlayerRef p, LivingRef target) {
    return target.has(EntityTrait.TAMEABLE) && animals().isTamed(target) && isOwnedBy(target, p.uuid());
  }

  private static boolean isOwnedBy(EntityRef tameable, UUID ownerId) {
    UUID tameOwner = tameable.tameOwner();
    return tameOwner != null && ownerId.equals(tameOwner);
  }

  private static AnimalOps animals() {
    return AdaptApi.platform().host().animals();
  }

  /** The most pets one command ever sends. */
  public static int everyPet() {
    return HARD_MAX_PETS;
  }

  public static int petLimit(int configured) {
    return Math.max(1, Math.min(configured, HARD_MAX_PETS));
  }

  public static boolean isCommandGesture(InteractAction action, Hand hand) {
    return hand == Hand.MAIN_HAND && (action == InteractAction.LEFT_CLICK_AIR || action == InteractAction.LEFT_CLICK_BLOCK);
  }

  public static boolean isCombatCapableTameable(EntityRef entity) {
    return entity instanceof MobRef && entity.has(EntityTrait.TAMEABLE) && COMBAT_PETS.contains(entity.type());
  }

  static int boneAmountAfterSuccessfulCommand(GameMode gameMode, int currentAmount) {
    return gameMode == GameMode.CREATIVE ? currentAmount : Math.max(0, currentAmount - 1);
  }

  static double focusDamageBonus(int amplifier) {
    return 3.0D * (amplifier + 1);
  }

  static double focusSpeedScalar(int amplifier) {
    return 0.2D * (amplifier + 1);
  }

  private record FocusState(UUID petId, MobRef pet, PlayerRef owner, UUID ownerId, LivingRef target, long generation,
                            boolean restoreSitting) {
  }

  private record TargetPolicySnapshot(Loc location, boolean player, boolean protectedFriendly) {
  }

  private record GlowState(PlayerRef viewer, UUID targetId, int runtimeEntityId, long generation) {
  }
}
