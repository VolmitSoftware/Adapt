package art.arcane.adapt.content.mutation.pairs.enchanting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Binding;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.enchanting.EnchantingCues;
import art.arcane.adapt.content.input.BindingRoute;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.skill.EnchantingDeclarations;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.EntityTrait;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.entity.EntityDeathEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Vec3;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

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
  private static final List<Id> INKS = List.of(SHARPNESS, SMITE, FIRE_ASPECT, KNOCKBACK, LOOTING);

  private final Map<UUID, Ink> inked = new ConcurrentHashMap<>();
  private Subscription scriptKey = Subscription.NONE;

  public KnuckleScript(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("ink_sac"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationMillisByLevel, level), 0), 1);
  }

  @Override
  protected void onRuntimeActivated() {
    scriptKey.cancel();
    scriptKey = BindingRoute.on(this, EnchantingDeclarations.KNUCKLE_SCRIPT, this::pressed);
  }

  @Override
  public void unregister() {
    scriptKey.cancel();
    scriptKey = Subscription.NONE;
    super.unregister();
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (!BindingRoute.vanilla(e.player(), EnchantingDeclarations.KNUCKLE_SCRIPT)) {
      return;
    }
    PlayerRef player = e.player();
    if (e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND || !player.isSneaking()
        || getActiveLevel(player) <= 0 || inks(player.inventory().mainHand()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, e);
  }

  private void pressed(PlayerRef player) {
    if (getActiveLevel(player) <= 0 || inks(player.inventory().mainHand()).isEmpty()) {
      return;
    }
    fire(player, null, player.location(), false, EnchantingDeclarations.KNUCKLE_SCRIPT);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef player = use.player();
    Map<Id, Integer> inks = inks(player.inventory().mainHand());
    if (inks.isEmpty() || (context(PlayerInteractEvent.class) == null && context(Binding.class) == null)) {
      return Outcome.MISSED;
    }
    ItemRef left = player.inventory().mainHand().copy();
    left.setAmount(left.amount() - 1);
    player.inventory().setMainHand(left.amount() <= 0 ? AdaptApi.platform().host().items().empty() : left);
    long millis = byLevel(getConfig().durationMillisByLevel, use.level());
    inked.put(player.uuid(), new Ink(inks, System.currentTimeMillis() + millis));
    EnchantingCues.play(this, player.location().add(0, 1D, 0), EnchantingDeclarations.CUE_KNUCKLE_INK, FxArgs.EMPTY, FxPriority.TRANSITION, player,
        (FxEmitter fx) -> fx
            .particle(Particles.SQUID_INK, 10, 0, 0.3D, 0, 0.3D, 0.02D)
            .sound(Sounds.ITEM_BOOK_PAGE_TURN, 0.8F, 0.8F));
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
    double bonus = 0D;
    int sharpness = ink.getOrDefault(SHARPNESS, 0);
    if (sharpness > 0) {
      bonus += 0.5D + (0.5D * sharpness);
    }
    int smite = ink.getOrDefault(SMITE, 0);
    if (smite > 0 && target.has(EntityTrait.UNDEAD)) {
      bonus += 2.5D * smite;
    }
    e.setDamage(e.damage() + bonus);
    int fire = ink.getOrDefault(FIRE_ASPECT, 0);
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
    int looting = live(killer).getOrDefault(LOOTING, 0);
    List<ItemRef> drops = e.drops();
    for (int i = 0; i < looting; i++) {
      if (ThreadLocalRandom.current().nextDouble() < getConfig().lootingChance) {
        ItemRef extra = drops.get(ThreadLocalRandom.current().nextInt(drops.size())).copy();
        extra.setAmount(1);
        drops.add(extra);
      }
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    inked.remove(e.player().uuid());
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
    ItemRef hand = player.inventory().mainHand();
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
