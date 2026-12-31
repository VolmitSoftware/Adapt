package art.arcane.adapt.content.mutation.pairs.swords;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.viewer.ClientStatePort;
import art.arcane.adapt.content.adaptation.chronos.ChronosCues;
import art.arcane.adapt.content.adaptation.chronos.ChronosTimeInABottle;
import art.arcane.adapt.content.adaptation.sword.SwordsPairCues;
import art.arcane.adapt.content.item.ChronoTimeBottle;
import art.arcane.adapt.content.mutation.pairs.CritMarks;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerInventoryRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerAnimationEvent;
import art.arcane.adapt.platform.fx.ParticleSpec;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Swords leading Chronos, first ability: a critical sword hit with a carried chrono bottle holding time opens a stolen
 * window. Inside it every swing comes out fully charged, at most one every few ticks and each paid with bottled time,
 * and every sword hit lands as a critical.
 */
public final class StolenSecond extends PairAbility<StolenSecond.Config> {
  private static final String SURGE_SLOT = "surge";
  private static final int STORAGE_SLOTS = 36;
  private static final int OFF_HAND_SLOT = 40;
  private static final long TICK_MILLIS = 50L;

  private final Set<UUID> surging = ConcurrentHashMap.newKeySet();
  private final Map<UUID, Window> windows = playerState();

  public StolenSecond(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("compass"));
    requires(ChronosTimeInABottle.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(getConfig().windowMillis, 1), 1);
    statLore(v, Format.duration(getConfig().bottleSecondsPerSwing * 1000D, 1), 2);
    statLore(v, Format.duration(super.cooldownMillis(level), 0), 3);
  }

  /** The cooldown runs from the end of the window, so it is the configured wait plus the window itself. */
  @Override
  public long cooldownMillis(int level) {
    return super.cooldownMillis(level) + getConfig().windowMillis;
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH)
  public void boost(EntityDamageByEntityEvent e) {
    if (e.isCancelled() || windows.isEmpty()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null || !open(combat.attacker()) || CritMarks.isCritical(e)) {
      return;
    }
    double factor = combat.target() instanceof PlayerRef ? getConfig().playerCritMultiplier : getConfig().critMultiplier;
    e.setDamage(e.damage() * factor);
    CritMarks.mark(e);
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.MONITOR)
  public void on(EntityDamageByEntityEvent e) {
    if (e.isCancelled()) {
      return;
    }
    MeleeContext combat = resolveMeleeContext(e, ItemKinds::isSword);
    if (combat == null) {
      return;
    }
    PlayerRef player = combat.attacker();
    if (surging.remove(player.uuid())) {
      AdaptAttributeService.get().remove(player, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED);
    }
    if (CritMarks.isCritical(e) && bottleSlot(player) >= 0) {
      fire(player, combat.target(), combat.target().location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerAnimationEvent e) {
    PlayerRef player = e.player();
    if (e.isCancelled() || e.animation() != PlayerAnimationEvent.Animation.ARM_SWING || !open(player)
        || !SwordsKit.isSword(player.inventory().mainHand())) {
      return;
    }
    Window window = windows.get(player.uuid());
    long now = now();
    if (now - window.lastFree() < getConfig().minSpacingTicks) {
      return;
    }
    if (!ChronoTimeBottle.spendCarried(player, getConfig().bottleSecondsPerSwing)) {
      windows.remove(player.uuid());
      return;
    }
    windows.put(player.uuid(), new Window(window.until(), now));
    charge(player);
    swingFx(player);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    long now = now();
    windows.put(player.uuid(), new Window(now + Math.max(1L, getConfig().windowMillis / TICK_MILLIS),
        now - getConfig().minSpacingTicks));
    HudStatus.cooldown(player, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  /** Whether the player's stolen window is still open; an expired one is dropped. */
  private boolean open(PlayerRef player) {
    Window window = windows.get(player.uuid());
    if (window == null) {
      return false;
    }
    if (now() >= window.until()) {
      windows.remove(player.uuid());
      return false;
    }
    return true;
  }

  private static long now() {
    return AdaptApi.platform().host().currentTick();
  }

  private void charge(PlayerRef player) {
    ClientStatePort client = ClientStatePort.current();
    if (client.renders(player)) {
      AdaptApi.scheduler().runEntity(player, () -> client.attackCharge(player, 1F), 1L);
      return;
    }
    surging.add(player.uuid());
    AdaptAttributeService.get().applyTimed(player, getId().toString(), SURGE_SLOT, Attributes.ATTACK_SPEED,
        getConfig().attackSpeedSurge, AttributeOperation.ADD_MULTIPLIED_BASE, getConfig().surgeTicks);
  }

  private void swingFx(PlayerRef player) {
    Vec3 hand = FxAnchors.side(player, Hand.MAIN_HAND).multiply(0.45D).add(0D, 1.0D, 0D);
    Vec3 along = LungeHelpers.facing(player).add(0D, 0.6D, 0D).normalize().multiply(0.6D);
    ParticleSpec sand = ChronosCues.fallingSand();
    cue(player, FxCue.of(SwordsPairCues.STOLEN_SECOND), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter emitter) -> {
          for (int grain = 0; grain < 6; grain++) {
            Vec3 at = hand.add(along.multiply(grain / 5D));
            emitter.particle(sand, 1, at.x(), at.y(), at.z(), 0.1D, 0D);
          }
          Vec3 tip = hand.add(along);
          emitter.particle(Particles.dust(SkillMaterial.CHRONOS_BRASS, 0.6F), 2, tip.x(), tip.y(), tip.z(), 0.05D, 0D);
          emitter.sound(Sounds.BLOCK_NOTE_BLOCK_HAT, 0.5F, 1.9F);
        });
    SwordsPack.card(this, player.location().add(hand), player, PackLook.SAND_SMALL, null, 0.25D, 8);
  }

  /** The inventory or off-hand slot of a chrono bottle holding at least one swing's time, or -1. */
  private int bottleSlot(PlayerRef player) {
    PlayerInventoryRef inventory = player.inventory();
    int size = Math.min(STORAGE_SLOTS, inventory.size());
    for (int slot = 0; slot < size; slot++) {
      if (charged(inventory.item(slot))) {
        return slot;
      }
    }
    return inventory.size() > OFF_HAND_SLOT && charged(inventory.item(OFF_HAND_SLOT)) ? OFF_HAND_SLOT : -1;
  }

  private boolean charged(ItemRef item) {
    return item != null && !item.isEmpty() && ChronoTimeBottle.isBindableItem(item)
        && ChronoTimeBottle.getStoredSeconds(item) >= getConfig().bottleSecondsPerSwing;
  }

  /** An open stolen window: the tick it ends and the tick of the last free swing. */
  private record Window(long until, long lastFree) {
  }

  @ConfigDescription("A critical sword hit spends bottled time to open a window where every swing is fully charged and lands as a critical.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "How long the stolen window stays open, in milliseconds.", impact = "Higher values give more free swings per crit.")
    long windowMillis = 3_000L;
    @ConfigDoc(value = "Fewest ticks between two free swings.", impact = "Lower values swing faster but land inside the target's invulnerability; 10 clears it.")
    int minSpacingTicks = 10;
    @ConfigDoc(value = "Stored seconds one free swing takes from a chrono bottle.", impact = "Higher values drain bottles faster.")
    double bottleSecondsPerSwing = 1D;
    @ConfigDoc(value = "Damage multiplier of a hit inside the window against creatures.", impact = "Higher values hit harder.")
    double critMultiplier = 1.5D;
    @ConfigDoc(value = "Damage multiplier of a hit inside the window against players.", impact = "Higher values hit players harder.")
    double playerCritMultiplier = 1.25D;
    @ConfigDoc(value = "Attack speed added, as a multiple of your base, for a free swing on clients without the Adapt mod.", impact = "Higher values charge the swing faster; 9 charges it within a tick.")
    double attackSpeedSurge = 9D;
    @ConfigDoc(value = "Ticks the swing surge waits for the swing to land on clients without the Adapt mod.", impact = "Higher values give more time to land the charged hit.")
    int surgeTicks = 12;

    public Config() {
      cooldownMillisByLevel = new long[]{8_000L, 7_000L, 6_000L};
    }
  }
}
