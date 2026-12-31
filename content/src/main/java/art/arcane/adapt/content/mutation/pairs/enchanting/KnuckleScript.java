package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.Fx;
import art.arcane.adapt.api.fx.FxAnchors;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxAttach;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.mutation.pairs.EnchantBoost;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerInventorySlotChangeEvent;
import art.arcane.adapt.platform.event.player.PlayerItemHeldEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.event.player.PlayerSwapHandItemsEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Rgb;
import art.arcane.adapt.platform.value.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Enchanting leading Unarmed, first ability: sneak and use a weapon book to ink your fists with it for a while;
 * bare hand punches then use its Sharpness, Smite, Fire Aspect, Knockback or Looting.
 */
public final class KnuckleScript extends PairAbility<KnuckleScript.Config> {
  private static final Id SHARPNESS = Id.minecraft("sharpness");
  private static final Id SMITE = Id.minecraft("smite");
  private static final Id FIRE_ASPECT = Id.minecraft("fire_aspect");
  private static final Id KNOCKBACK = Id.minecraft("knockback");
  private static final Id LOOTING = Id.minecraft("looting");
  private static final Id INK_SAC_USE = Id.minecraft("item.ink_sac.use");
  private static final List<Id> INKS = List.of(SHARPNESS, SMITE, FIRE_ASPECT, KNOCKBACK, LOOTING);

  private final Map<UUID, Ink> inked = new ConcurrentHashMap<>();
  private final Map<UUID, FxAttach> wraps = new ConcurrentHashMap<>();

  public KnuckleScript(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
  }

  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || getActiveLevel(player) <= 0 || inks(player.inventory().mainHand()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Map<Id, Integer> inks = inks(player.inventory().mainHand());
    if (inks.isEmpty() || context(PlayerInteractEvent.class) == null) {
      return Outcome.MISSED;
    }
    ItemRef left = player.inventory().mainHand().copy();
    left.setAmount(left.amount() - 1);
    player.inventory().setMainHand(left.amount() <= 0 ? AdaptApi.platform().host().items().empty() : left);
    long millis = byLevel(getConfig().durationMillisByLevel, use.level());
    long now = System.currentTimeMillis();
    Ink ink = new Ink(inks, now + millis);
    inked.put(player.uuid(), ink);
    EnchantingCues.play(this, FxAnchors.hand(player, Hand.MAIN_HAND), EnchantingDeclarations.CUE_KNUCKLE_INK, FxArgs.EMPTY,
        FxPriority.TRANSITION, player, (FxEmitter fx) -> fx
            .particle(Particles.SQUID_INK, 6, 0, 0, 0, 0.12D, 0.02D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 0.8F)
            .sound(INK_SAC_USE, 0.6F, 1F));
    HudStatus.duration(player.uuid(), this, now, millis);
    wrap(player, ink, millis, barehanded(player));
    return Outcome.INSTANT;
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player) || !barehanded(player)) {
      return;
    }
    Map<Id, Integer> ink = live(player);
    if (ink.isEmpty()) {
      return;
    }
    EntityRef target = e.entity();
    if (target instanceof LivingRef living) {
      Map<Id, Integer> strike = Map.of(SHARPNESS, ink.getOrDefault(SHARPNESS, 0), SMITE, ink.getOrDefault(SMITE, 0));
      e.setDamage(e.damage() + EnchantBoost.damageBonus(strike, living, null, living instanceof PlayerRef));
    }
    int fire = ink.getOrDefault(FIRE_ASPECT, 0);
    EnchantingCues.play(this, FxAnchors.contact(target, player.location()), EnchantingDeclarations.CUE_KNUCKLE_INK_HIT,
        FxArgs.builder().color("rune", rune(ink)).flag("fire", fire > 0).build(), FxPriority.COMBAT, player,
        (FxEmitter fx) -> fx.particle(Particles.SQUID_INK, 2, 0, 0, 0, 0.08D, 0.01D));
    if (fire > 0) {
      target.setFireTicks(Math.max(target.fireTicks(), 80 * fire));
    }
    int knockback = ink.getOrDefault(KNOCKBACK, 0);
    Vec3 away = target.location().position().subtract(player.location().position()).withY(0D);
    if (knockback > 0 && away.lengthSquared() > 1.0E-6D) {
      target.setVelocity(away.normalize().multiply(0.5D * knockback).withY(0.1D));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDeathEvent e) {
    PlayerRef killer = e.killer();
    if (killer == null || e.directDamager() != killer || !barehanded(killer) || e.drops().isEmpty() || e.entity() instanceof PlayerRef) {
      return;
    }
    EnchantingPairKit.lootingDrops(this, killer, e.entity(), live(killer).getOrDefault(LOOTING, 0), getConfig().lootingChance,
        e.drops());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    inked.remove(e.player().uuid());
    FxAttach held = wraps.remove(e.player().uuid());
    if (held != null) {
      held.end();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemHeldEvent e) {
    rewrap(e.player(), e.player().inventory().item(e.newSlot()));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerSwapHandItemsEvent e) {
    rewrap(e.player(), e.mainHand());
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInventorySlotChangeEvent e) {
    if (e.slot() == e.player().inventory().heldSlot()) {
      rewrap(e.player(), e.newItem());
    }
  }

  /**
   * The ink wrap at the wrist for the length of the ink, shown while the main hand is empty; ended when the ink runs
   * out or the player leaves.
   */
  private void wrap(PlayerRef player, Ink ink, long millis, boolean bare) {
    FxAttach previous = wraps.remove(player.uuid());
    if (previous != null) {
      previous.end();
    }
    int ticks = (int) Math.max(1L, millis / 50L);
    FxAttach held = Fx.attach(this, player, new FxCue(EnchantingDeclarations.CUE_KNUCKLE_INK_HELD, wrapArgs(ink, bare, ticks)),
        FxKind.AESTHETIC, player);
    if (!held.active()) {
      return;
    }
    wraps.put(player.uuid(), held);
    AdaptApi.scheduler().runEntity(player, () -> {
      if (wraps.remove(player.uuid(), held)) {
        held.end();
      }
    }, ticks);
  }

  private void rewrap(PlayerRef player, @Nullable ItemRef main) {
    FxAttach held = wraps.get(player.uuid());
    Ink ink = inked.get(player.uuid());
    if (held == null || ink == null) {
      return;
    }
    int ticks = (int) Math.max(1L, (ink.until() - System.currentTimeMillis()) / 50L);
    held.update(wrapArgs(ink, empty(main), ticks));
  }

  private static FxArgs wrapArgs(Ink ink, boolean bare, int ticks) {
    return FxArgs.builder().color("rune", rune(ink.enchants())).flag("bare", bare).integer("ticks", ticks).build();
  }

  /** The rune colour of the strongest ink on the fists. */
  static Rgb rune(Map<Id, Integer> ink) {
    Id strongest = null;
    int best = 0;
    for (Map.Entry<Id, Integer> entry : ink.entrySet()) {
      if (entry.getValue() > best) {
        best = entry.getValue();
        strongest = entry.getKey();
      }
    }
    return EnchantingPairKit.runeColor(strongest == null ? SHARPNESS : strongest);
  }

  private Map<Id, Integer> live(PlayerRef player) {
    Ink ink = inked.get(player.uuid());
    if (ink == null) {
      return Map.of();
    }
    if (ink.until() <= System.currentTimeMillis()) {
      inked.remove(player.uuid(), ink);
      return Map.of();
    }
    return ink.enchants();
  }

  private static boolean barehanded(PlayerRef player) {
    return empty(player.inventory().mainHand());
  }

  private static boolean empty(@Nullable ItemRef hand) {
    return hand == null || hand.isEmpty() || hand.type().isAir();
  }

  private static Map<Id, Integer> inks(ItemRef book) {
    Map<Id, Integer> inks = new LinkedHashMap<>();
    if (!EnchantingPairKit.isChargeableBook(book)) {
      return inks;
    }
    for (Id enchant : INKS) {
      Integer level = book.storedEnchantments().get(enchant);
      if (level != null && level > 0) {
        inks.put(enchant, level);
      }
    }
    return inks;
  }

  private record Ink(Map<Id, Integer> enchants, long until) {
  }

  @ConfigDescription("Sneak and use a weapon book to ink your fists with its enchantments for a while.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Milliseconds the ink lasts at levels 1, 2 and 3.", impact = "Higher values keep fists inked longer.")
    long[] durationMillisByLevel = {300_000L, 600_000L, 1_200_000L};
    @ConfigDoc(value = "Chance each inked Looting level adds one more drop.", impact = "Higher values give more drops.")
    double lootingChance = 0.5D;
  }
}
