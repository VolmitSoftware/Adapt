package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.Adaptation;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.PackLook;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.SkillMaterial;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.item.ItemKinds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.blocking.GuardFx;
import art.arcane.adapt.content.adaptation.crafting.CrafterHeld;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.ShieldDisableEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Crafting leading Axes, second ability: axes you crafted swing faster while you hold them, less against players, and a
 * shield you disable stays safe from you for a while after it comes back up.
 */
public final class BalancedHaft extends PairAbility<BalancedHaft.Config> {
  private static final String SLOT = "balanced_haft";
  private static final Id SCRAPE = Id.minecraft("item.axe.scrape");
  private static final double TICKS_PER_SECOND = 20D;
  private static final double MIN_SWING_SHARE = 0.2D;

  private final Map<UUID, Long> swings = playerState();
  private final Map<UUID, Map<UUID, Long>> disables = playerState();
  private final Subscription held;

  public BalancedHaft(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("stick"));
    held = CrafterHeld.track(this, ItemKinds::isAxe, this::hold, this::release);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().speedByLevel, level), 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().playerSpeedByLevel, level), 0), 2);
    statLore(v, Format.duration(getConfig().shieldDisableSpacingMillis, 0), 3);
  }

  @Override
  public void unregister() {
    held.cancel();
    swings.clear();
    disables.clear();
    super.unregister();
  }

  private void hold(PlayerRef player, ItemRef axe) {
    int level = getActiveLevel(player);
    AdaptAttributeService.get().apply(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED,
        byLevel(getConfig().speedByLevel, level), AttributeOperation.ADD_MULTIPLIED_BASE);
    Loc hand = FxAnchors.hand(player, Hand.MAIN_HAND);
    FxArgs args = FxArgs.builder().flag("swing", false).id("item", axe.type()).vector("direction", flat(player)).build();
    cue(hand, new FxCue(CraftingPairCues.BALANCED_HAFT, args), FxPriority.AMBIENT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.sound(SCRAPE, 0.35F, 1.4F));
  }

  private void release(PlayerRef player) {
    AdaptAttributeService.get().remove(player, getId().toString(), SLOT, Attributes.ATTACK_SPEED);
    swings.remove(player.uuid());
  }

  @LearnerOnly(Actor.DAMAGER)
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(EntityDamageByEntityEvent e) {
    Adaptation.MeleeContext hit = resolveMeleeContext(e, ItemKinds::isAxe);
    if (hit == null || !Forging.craftedBy(hit.weapon(), hit.attacker())) {
      return;
    }
    fire(hit.attacker(), hit.target(), hit.target().location(), false, new Swing(e, hit.target()));
  }

  @Override
  public Outcome run(BlockUse use) {
    Swing swing = context(Swing.class);
    if (swing == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    long now = AdaptApi.platform().host().currentTick();
    Long last = swings.put(player.uuid(), now);
    double speed = AdaptAttributeService.get().value(player, Attributes.ATTACK_SPEED);
    boolean timed = last != null && speed > 0D;
    double charge = timed ? charge(now - last, speed) : 1D;
    if (timed && swing.target() instanceof PlayerRef) {
      double playerSpeed = speed * (1D + byLevel(getConfig().playerSpeedByLevel, use.level()))
          / (1D + byLevel(getConfig().speedByLevel, use.level()));
      swing.hit().setDamage(swing.hit().damage() * swingShare(charge(now - last, playerSpeed)) / swingShare(charge));
    }
    if (charge >= 1D) {
      swept(player, swing.target());
    }
    return Outcome.QUIET;
  }

  /** Vanilla attack charge after {@code ticks} at {@code speed} swings per second. */
  static double charge(long ticks, double speed) {
    return Math.max(0D, Math.min(1D, (ticks + 0.5D) * speed / TICKS_PER_SECOND));
  }

  /** Vanilla share of a swing's damage at {@code charge}. */
  static double swingShare(double charge) {
    return MIN_SWING_SHARE + charge * charge * (1D - MIN_SWING_SHARE);
  }

  private void swept(PlayerRef player, LivingRef target) {
    Vec3 look = flat(player);
    Loc at = FxAnchors.contact(target, player.eyeLocation());
    FxArgs args = FxArgs.builder().flag("swing", true).id("item", player.inventory().mainHand().type())
        .vector("direction", look).build();
    cue(at, new FxCue(CraftingPairCues.BALANCED_HAFT, args), FxPriority.COMBAT, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx.particle(Particles.SWEEP_ATTACK, 1, 0, 0, 0, 0D, 0D));
    GuardFx.packCard(this, at, player, PackLook.FRAGMENT, SkillMaterial.AXES_BARK, 0.2D, GuardFx.facing(look), 3,
        (PlayerRef viewer) -> true);
  }

  private static Vec3 flat(PlayerRef player) {
    Vec3 look = player.location().direction().withY(0D);
    return look.lengthSquared() <= 1.0E-6D ? new Vec3(0D, 0D, 1D) : look.normalize();
  }

  /** Refuses a disable by this crafter's marked axe of a shield the same crafter disabled within the spacing. */
  @Handle(priority = EventPriority.HIGH, ignoreCancelled = true)
  public void on(ShieldDisableEvent e) {
    PlayerRef attacker = crafter(e);
    if (attacker == null) {
      return;
    }
    Long last = disables.getOrDefault(attacker.uuid(), Map.of()).get(e.player().uuid());
    if (last != null && System.currentTimeMillis() - last < getConfig().shieldDisableSpacingMillis) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = true)
  public void disabled(ShieldDisableEvent e) {
    PlayerRef attacker = crafter(e);
    if (attacker != null) {
      disables.computeIfAbsent(attacker.uuid(), (UUID id) -> new ConcurrentHashMap<>())
          .put(e.player().uuid(), System.currentTimeMillis());
    }
  }

  /** The attacker of {@code e} when it is a crafter with this ability holding an axe they crafted, else null. */
  private PlayerRef crafter(ShieldDisableEvent e) {
    if (!(e.attacker() instanceof PlayerRef attacker) || getActiveLevel(attacker) <= 0) {
      return null;
    }
    ItemRef hand = attacker.inventory().mainHand();
    return hand != null && ItemKinds.isAxe(hand) && Forging.craftedBy(hand, attacker) ? attacker : null;
  }

  /** One axe hit by the crafter and the creature it struck. */
  private record Swing(EntityDamageByEntityEvent hit, LivingRef target) {
  }

  @ConfigDescription("Axes you crafted swing faster in your hands, a little less against players, and shields you disable stay safe from you for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Attack speed added to a held axe you crafted at levels 1, 2 and 3, as a share of its base.", impact = "Higher values swing faster against creatures.")
    double[] speedByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Attack speed a swing at a player counts with at levels 1, 2 and 3, as a share of the axe's base.", impact = "Higher values swing faster against players.")
    double[] playerSpeedByLevel = {0.1D, 0.18D, 0.25D};
    @ConfigDoc(value = "Milliseconds after you disable a shield before your axe can disable it again.", impact = "Higher values give a shield user a longer safe window.")
    long shieldDisableSpacingMillis = 8_000L;
  }
}
