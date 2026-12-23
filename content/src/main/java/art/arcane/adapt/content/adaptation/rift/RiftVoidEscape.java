package art.arcane.adapt.content.adaptation.rift;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.ability.AbilityCharge;
import art.arcane.adapt.api.ability.AbilityRefundReason;
import art.arcane.adapt.api.content.DeathSaveSlot;
import art.arcane.adapt.api.content.SimpleAdaptation;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.TeleportCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.BlockFace;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.world.BlockRef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

/**
 * Void Skin's escape: lethal damage is cancelled and the player is teleported to a nearby safe spot, or the world
 * spawn, for a plain ender pearl or an offered chorus fruit payment. Failed moves return the original payment.
 */
public final class RiftVoidEscape {
  public static final DeathSaveSlot DEATH_SAVE = DeathSaveSlot.of(Id.adapt("rift_void_skin"));
  private static final double HARD_MAX_SEARCH_RADIUS = 16D;
  private static final int SAFE_SAMPLES = 32;
  private static final Id CHORUS_FRUIT = Id.minecraft("chorus_fruit");
  private static final String FRUIT_PREFIX = "chorus:";
  private static final List<Function<PlayerRef, @Nullable FruitPayment>> FRUIT_OFFERS = new CopyOnWriteArrayList<>();

  /** A learned alternative to the pearl cost. The callback runs only after a paid escape lands. */
  public record FruitPayment(int count, Consumer<PlayerRef> onPaid) {
  }

  public static Subscription offerFruit(Function<PlayerRef, @Nullable FruitPayment> offer) {
    FRUIT_OFFERS.add(offer);
    return () -> FRUIT_OFFERS.remove(offer);
  }
  private static final List<BiFunction<PlayerRef, @Nullable EntityRef, @Nullable Loc>> DESTINATIONS =
      new CopyOnWriteArrayList<>();

  private final SimpleAdaptation<?> owner;
  private final Consumer<PlayerRef> onEscape;
  private final Map<UUID, VoidEscape> pendingEscapes = new ConcurrentHashMap<>();
  private final DataKey<String> pearlReservationKey = DataKey.adapt("rift_void_skin_reserved_pearl", DataCodecs.STRING);
  private final AtomicBoolean acceptingEscapes = new AtomicBoolean(true);

  /**
   * One escape attempt. {@code reserve} pearls are never spent; the search keeps between the two radii; resistance
   * is applied on arrival.
   */
  public record Plan(int reserve, boolean spawnFallback, double searchRadius, double minRadius,
                     long cooldownMillis, int resistanceTicks, int resistanceAmplifier) {
  }

  /** {@code onEscape} runs on the player's thread once an escape lands and its pearl is paid. */
  public RiftVoidEscape(SimpleAdaptation<?> owner, Consumer<PlayerRef> onEscape) {
    this.owner = owner;
    this.onEscape = onEscape;
  }

  /**
   * Consulted when an escape saves the player, with whoever dealt the hit: the first spot that passes the arrival
   * checks replaces the random one; with none the usual spot is used.
   */
  public static Subscription destination(BiFunction<PlayerRef, @Nullable EntityRef, @Nullable Loc> override) {
    DESTINATIONS.add(override);
    return () -> DESTINATIONS.remove(override);
  }

  private @Nullable Loc overridden(PlayerRef p, EntityDamageEvent e) {
    if (DESTINATIONS.isEmpty()) {
      return null;
    }
    EntityRef killer = null;
    if (e instanceof EntityDamageByEntityEvent byEntity) {
      killer = byEntity.causingEntity() != null ? byEntity.causingEntity() : byEntity.damager();
    }
    for (BiFunction<PlayerRef, @Nullable EntityRef, @Nullable Loc> override : DESTINATIONS) {
      Loc spot = override.apply(p, killer);
      Loc admitted = spot == null ? null : RiftBlink.admitPredicted(owner, p, p.location(), spot);
      if (admitted != null) {
        return admitted;
      }
    }
    return null;
  }

  /** Whether the player is mid-escape, so lethal hits must not land. */
  public boolean isEscaping(PlayerRef player) {
    return pendingEscapes.containsKey(player.uuid());
  }

  public boolean isAccepting() {
    return acceptingEscapes.get();
  }

  public void activate() {
    acceptingEscapes.set(true);
    for (PlayerRef player : AdaptApi.platform().host().onlinePlayers()) {
      AdaptApi.scheduler().runEntity(player, () -> restoreStrandedReservation(player));
    }
  }

  public void deactivate() {
    acceptingEscapes.set(false);
    List<VoidEscape> operations = new ArrayList<>(pendingEscapes.values());
    pendingEscapes.clear();
    for (VoidEscape operation : operations) {
      PlayerRef player = AdaptApi.platform().host().player(operation.playerId());
      if (player != null) {
        AdaptApi.scheduler().runEntity(player, () -> refundReservation(
            player,
            operation.reservation(),
            AbilityRefundReason.ADAPTATION_DISABLED
        ));
      }
    }
  }

  /** Tries to escape a lethal hit; the hit is cancelled once the escape is reserved. */
  public void attempt(PlayerRef p, EntityDamageEvent e, Plan plan) {
    UUID id = p.uuid();
    if (pendingEscapes.containsKey(id)) {
      e.setCancelled(true);
      return;
    }
    long cooldownMillis = plan.cooldownMillis();
    long now = System.currentTimeMillis();
    long remainingCooldown = RiftVoidEscape.DEATH_SAVE.remaining(p, now);
    if (remainingCooldown > 0L) {
      AdaptApi.log().verbose("Void Skin skipped " + id + ": "
          + remainingCooldown + "ms cooldown left.");
      return;
    }

    FruitPayment fruit = offeredFruit(p);
    if (fruit == null && !hasPlainPearl(p, plan.reserve())) {
      AdaptApi.log().verbose("Void Skin skipped " + id + ": no eligible escape payment.");
      return;
    }

    Loc destination = overridden(p, e);
    if (destination == null) {
      destination = findSafeSpot(p, plan);
    }
    if (destination == null) {
      AdaptApi.log().verbose("Void Skin skipped " + id + ": no safe spot and no usable world spawn.");
      return;
    }

    Loc origin = p.location();
    destination = destination.withRotation(origin.yaw(), origin.pitch());
    EscapeReservation reservation = reservePayment(p, plan.reserve(), fruit);
    if (reservation == null) {
      AdaptApi.log().verbose("Void Skin skipped " + id + ": escape cost was refused.");
      return;
    }

    if (!RiftVoidEscape.DEATH_SAVE.activate(p, now, cooldownMillis)) {
      refundReservation(p, reservation, AbilityRefundReason.ACTIVATION_FAILED);
      return;
    }
    HudStatus.cooldown(id, owner, now, cooldownMillis);
    VoidEscape operation = new VoidEscape(id, origin, plan, reservation);
    pendingEscapes.put(id, operation);
    // Survive first. The promise is that lethal damage never kills while the
    // pearl is banked, so the kill is cancelled before the teleport gets a
    // chance to fail to even start.
    RiftVoidSkin.cancelLethalDamage(e, true);

    CompletableFuture<Boolean> teleport;
    try {
      RiftTeleports.blinking(p, destination);
      teleport = p.teleport(destination, TeleportCause.PLUGIN);
    } catch (RuntimeException exception) {
      pendingEscapes.remove(id, operation);
      refundReservation(p, reservation, AbilityRefundReason.ACTIVATION_FAILED);
      AdaptApi.log().error("RiftVoidEscape failed", exception);
      AdaptApi.log().error("Void Skin could not start an escape teleport for " + id + ".", null);
      return;
    }

    if (teleport == null) {
      pendingEscapes.remove(id, operation);
      refundReservation(p, reservation, AbilityRefundReason.ACTIVATION_FAILED);
      AdaptApi.log().error("Void Skin got no escape teleport future for " + id + ".", null);
      return;
    }

    teleport.whenComplete((Boolean success, Throwable failure) -> finishEscape(p, operation, success, failure));
  }

  public void quit(PlayerRef player) {
    VoidEscape operation = pendingEscapes.remove(player.uuid());
    if (operation != null) {
      refundReservation(player, operation.reservation(), AbilityRefundReason.PLAYER_LEFT);
    }
  }

  public void restoreStrandedReservation(PlayerRef player) {
    String token = player.data().get(pearlReservationKey);
    if (token == null) {
      return;
    }
    try {
      returnPayment(player, token);
      clearReservation(player, token);
    } catch (Throwable error) {
      AdaptApi.log().error("Void Skin could not recover a reserved payment for " + player.uuid() + ".", null);
      AdaptApi.log().error("RiftVoidEscape failed", error);
    }
  }

  private void finishEscape(PlayerRef p, VoidEscape operation, Boolean success, Throwable failure) {
    if (failure != null) {
      AdaptApi.log().error("RiftVoidEscape failed", failure);
      AdaptApi.log().error("Void Skin escape teleport failed for " + operation.playerId() + ".", null);
    }

    if (!AdaptApi.scheduler().runEntity(p, () -> {
      if (!pendingEscapes.remove(operation.playerId(), operation)) {
        return;
      }
      if (failure != null || !Boolean.TRUE.equals(success) || !p.isOnline()) {
        refundReservation(p, operation.reservation(), AbilityRefundReason.ACTIVATION_FAILED);
        return;
      }

      if (!settleReservation(p, operation.reservation())) {
        return;
      }
      p.setFallDistance(0f);
      // The game takes the icon flag of the newer effect, so a guard the save just gave keeps its icon here.
      EffectInstance held = p.effect(RiftVoidSkin.RESISTANCE);
      p.addEffect(EffectInstance.of(RiftVoidSkin.RESISTANCE, operation.plan().resistanceTicks(), operation.plan().resistanceAmplifier())
          .withAmbient(true).withParticles(false).withIcon(held != null && held.icon()));
      Loc actualDestination = p.location();
      RiftVoidSkin.escapeFx(owner, p, operation.origin(), actualDestination);
      onEscape.accept(p);
      EscapeReservation paid = operation.reservation();
      if (paid.defaultConsumed() && paid.fruit() != null) {
        paid.fruit().onPaid().accept(p);
      }
    })) {
      if (pendingEscapes.remove(operation.playerId(), operation)
          && operation.reservation().resolved().compareAndSet(false, true)) {
        owner.refundCost(operation.reservation().charge().activationId(), AbilityRefundReason.ACTIVATION_FAILED);
        AdaptApi.log().error("Void Skin stranded an escape for " + operation.playerId()
            + "; the reserved payment returns on rejoin.", null);
      }
    }
  }

  private Loc findSafeSpot(PlayerRef p, Plan plan) {
    Loc origin = p.location();
    double maxRadius = Math.max(3D, Math.min(HARD_MAX_SEARCH_RADIUS, plan.searchRadius()));
    double minRadius = Math.min(maxRadius - 1D, Math.max(2D, plan.minRadius()));
    Loc best = null;
    double bestDistance = -1D;
    for (int i = 0; i < SAFE_SAMPLES; i++) {
      double angle = ThreadLocalRandom.current().nextDouble(Math.PI * 2D);
      double distance = minRadius + ThreadLocalRandom.current().nextDouble(maxRadius - minRadius);
      double dx = Math.cos(angle) * distance;
      double dz = Math.sin(angle) * distance;
      Loc feet = origin.add(dx, 0, dz);
      if (!AdaptApi.scheduler().owns(feet)) {
        continue;
      }
      Loc resolved = resolveStandable(feet.world().blockAt(feet), 4);
      if (resolved == null) {
        continue;
      }
      double resolvedDistance = resolved.distanceSquared(origin);
      if (resolvedDistance > bestDistance) {
        bestDistance = resolvedDistance;
        best = resolved;
      }
    }
    return best != null ? best : plan.spawnFallback() ? RiftVoidSkin.worldSpawnFallback(p.world()) : null;
  }

  public static Loc resolveStandable(BlockRef base, int vertical) {
    for (int dy = 0; dy <= vertical; dy++) {
      BlockRef up = base.relative(0, dy, 0);
      if (isStandable(up)) {
        return up.location().add(0.5, 0, 0.5);
      }
      BlockRef down = base.relative(0, -dy, 0);
      if (isStandable(down)) {
        return down.location().add(0.5, 0, 0.5);
      }
    }
    return null;
  }

  private static boolean isStandable(BlockRef feet) {
    BlockRef head = feet.relative(BlockFace.UP);
    BlockRef ground = feet.relative(BlockFace.DOWN);
    return feet.isPassable()
        && head.isPassable()
        && ground.isSolid()
        && !RiftVoidSkin.HAZARDS.contains(ground.type())
        && !RiftVoidSkin.HAZARDS.contains(feet.type())
        && !RiftVoidSkin.HAZARDS.contains(head.type());
  }

  private static boolean hasPlainPearl(PlayerRef p, int reserve) {
    return RiftPearls.plainPearls(p) > reserve;
  }

  private static @Nullable FruitPayment offeredFruit(PlayerRef player) {
    for (Function<PlayerRef, @Nullable FruitPayment> offer : FRUIT_OFFERS) {
      FruitPayment fruit = offer.apply(player);
      if (fruit != null && fruit.count() > 0 && fruit.count() <= 64 && plainFruit(player, fruit.count(), false)) {
        return fruit;
      }
    }
    return null;
  }

  private static boolean plainFruit(PlayerRef player, int amount, boolean take) {
    PlayerInventoryRef inventory = player.inventory();
    ItemRef unit = AdaptApi.platform().host().items().create(CHORUS_FRUIT, 1);
    List<ItemRef> contents = inventory.contents();
    int count = 0;
    for (ItemRef item : contents) {
      if (item != null && CHORUS_FRUIT.equals(item.type()) && item.isSimilar(unit)) {
        count += item.amount();
      }
    }
    if (!take || count < amount) {
      return count >= amount;
    }
    for (int slot = 0; slot < contents.size() && amount > 0; slot++) {
      ItemRef stack = contents.get(slot);
      if (stack == null || !CHORUS_FRUIT.equals(stack.type()) || !stack.isSimilar(unit)) {
        continue;
      }
      int used = Math.min(stack.amount(), amount);
      if (used == stack.amount()) {
        inventory.clear(slot);
      } else {
        inventory.setItem(slot, stack.copyWithAmount(stack.amount() - used));
      }
      amount -= used;
    }
    return amount == 0;
  }

  private @Nullable EscapeReservation reservePayment(PlayerRef p, int reserve, @Nullable FruitPayment fruit) {
    if (fruit == null && !hasPlainPearl(p, reserve)) {
      return null;
    }
    int count = fruit == null ? 1 : fruit.count();
    String token = (fruit == null ? "" : FRUIT_PREFIX + count + ":") + UUID.randomUUID();
    AtomicBoolean defaultConsumed = new AtomicBoolean();
    Id type = fruit == null ? RiftVoidSkin.ENDER_PEARL : CHORUS_FRUIT;
    ItemRef unit = AdaptApi.platform().host().items().create(type, 1);
    AbilityCharge charge = owner.payItemCostDeferred(p, fruit == null ? "pearl" : "chorus", unit, count, () -> {
      boolean taken = fruit == null ? RiftPearls.takePlainPearl(p) : plainFruit(p, count, true);
      if (!taken) {
        return false;
      }
      p.data().set(pearlReservationKey, token);
      defaultConsumed.set(true);
      return true;
    });
    return charge.allowed()
        ? new EscapeReservation(charge, token, defaultConsumed.get(), new AtomicBoolean(), fruit)
        : null;
  }

  private void refundReservation(PlayerRef p, EscapeReservation reservation, AbilityRefundReason reason) {
    if (!reservation.resolved().compareAndSet(false, true)) {
      return;
    }
    owner.refundCost(reservation.charge().activationId(), reason);
    if (!reservation.defaultConsumed() || !ownsReservation(p, reservation.token())) {
      return;
    }

    try {
      returnPayment(p, reservation.token());
      clearReservation(p, reservation.token());
    } catch (Throwable error) {
      AdaptApi.log().error("Void Skin could not return a reserved ender pearl to " + p.uuid() + ".", null);
      AdaptApi.log().error("RiftVoidEscape failed", error);
    }
  }

  private boolean settleReservation(PlayerRef player, EscapeReservation reservation) {
    if (!reservation.resolved().compareAndSet(false, true)) {
      return false;
    }
    if (reservation.defaultConsumed() && !ownsReservation(player, reservation.token())) {
      owner.refundCost(reservation.charge().activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return false;
    }
    boolean settled = owner.settleCost(reservation.charge().activationId());
    if (!RiftVoidSkin.acceptSettlement(
        reservation.defaultConsumed(),
        reservation.charge().defaultCostSuppressed(),
        settled
    )) {
      owner.refundCost(reservation.charge().activationId(), AbilityRefundReason.ACTIVATION_FAILED);
      return false;
    }
    if (reservation.defaultConsumed()) {
      clearReservation(player, reservation.token());
    }
    return true;
  }

  /** Unprefixed reservation tokens from earlier releases always represent a single pearl. */
  private static void returnPayment(PlayerRef player, String token) {
    int count = 1;
    Id type = RiftVoidSkin.ENDER_PEARL;
    if (token.startsWith(FRUIT_PREFIX)) {
      count = Integer.parseInt(token.substring(FRUIT_PREFIX.length(), token.indexOf(':', FRUIT_PREFIX.length())));
      if (count < 1 || count > 64) {
        throw new IllegalArgumentException("Invalid reserved chorus fruit count");
      }
      type = CHORUS_FRUIT;
    }
    for (ItemRef leftover : player.inventory().addItem(AdaptApi.platform().host().items().create(type, count))) {
      player.world().dropItemNaturally(player.location().position(), leftover);
    }
  }

  private boolean ownsReservation(PlayerRef player, String token) {
    return token.equals(player.data().get(pearlReservationKey));
  }

  private void clearReservation(PlayerRef player, String token) {
    if (ownsReservation(player, token)) {
      player.data().remove(pearlReservationKey);
    }
  }

  private record EscapeReservation(AbilityCharge charge, String token, boolean defaultConsumed, AtomicBoolean resolved,
                                   @Nullable FruitPayment fruit) {
  }

  private record VoidEscape(UUID playerId, Loc origin, Plan plan, EscapeReservation reservation) {
  }
}
