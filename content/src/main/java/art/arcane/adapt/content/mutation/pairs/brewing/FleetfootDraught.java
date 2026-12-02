package art.arcane.adapt.content.mutation.pairs.brewing;

import art.arcane.adapt.content.declare.AdaptIds;
import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.world.BlockOwners;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.data.DataCodecs;
import art.arcane.adapt.platform.data.DataKey;
import art.arcane.adapt.platform.entity.EffectInstance;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.inventory.BrewEvent;
import art.arcane.adapt.platform.event.player.EntityExhaustionEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Brewing leading Agility, first ability: Swiftness and Leaping potions from your stand carry your footwork. Whoever
 * drinks one runs as with Marathoner, sprinting costs less hunger, and Featherfoot, sprinting tramples nothing; a
 * Leaping brew from the second level also gives Roll Landing, a crouched landing takes half the fall. The potion is
 * stamped with the level when it is brewed.
 */
public final class FleetfootDraught extends PairAbility<FleetfootDraught.Config> {
  static final DataKey<Integer> FOOTWORK = DataKey.adapt("fleetfoot_level", DataCodecs.INT);
  private static final Id SPEED = Id.minecraft("speed");
  private static final Id JUMP_BOOST = Id.minecraft("jump_boost");
  private static final Set<Id> TRAMPLED = Set.of(Id.minecraft("farmland"), Id.minecraft("sweet_berry_bush"));
  private final Map<UUID, Footwork> runners = new ConcurrentHashMap<>();

  public FleetfootDraught(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("leather_boots"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().hungerSavedByLevel, level), 0), 1);
    statLore(v, level >= getConfig().rollLandingLevel ? Format.pc(getConfig().rollLandingShare, 0) : "-", 2);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(BrewEvent e) {
    UUID owner = e.isCancelled() ? null : BlockOwners.owner(e.block()).orElse(null);
    PlayerRef brewer = owner == null ? null : AdaptApi.platform().host().player(owner);
    if (brewer != null && getActiveLevel(brewer) > 0) {
      fire(brewer, null, e.block().center(), false, e);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerItemConsumeEvent e) {
    Integer level = e.isCancelled() ? null : e.item().data().get(FOOTWORK);
    if (level == null) {
      return;
    }
    long longest = 0L;
    for (EffectInstance effect : Brews.effects(e.item())) {
      longest = Math.max(longest, effect.durationTicks() * 50L);
    }
    boolean roll = level >= getConfig().rollLandingLevel && Brews.carries(Brews.effects(e.item()), List.of(JUMP_BOOST));
    runners.put(e.player().uuid(), new Footwork(level, roll, System.currentTimeMillis() + longest));
    Brews.mark(e.player(), AdaptIds.Effects.FLEETFOOT, (int) (longest / 50L), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityExhaustionEvent e) {
    Footwork footwork = active(e.player());
    if (footwork != null && e.reason() == EntityExhaustionEvent.Reason.SPRINT) {
      e.setExhaustion((float) (e.exhaustion() * (1D - byLevel(getConfig().hungerSavedByLevel, footwork.level()))));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(PlayerInteractEvent e) {
    if (e.action() == InteractAction.PHYSICAL && e.clickedBlock() != null && e.player().isSprinting()
        && TRAMPLED.contains(e.clickedBlock().type()) && active(e.player()) != null) {
      e.setCancelled(true);
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player) || !player.isSneaking()) {
      return;
    }
    Footwork footwork = active(player);
    if (footwork != null && footwork.roll()) {
      e.setDamage(e.damage() * (1D - getConfig().rollLandingShare));
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    runners.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    BrewEvent e = context(BrewEvent.class);
    if (e == null) {
      return Outcome.MISSED;
    }
    int stamped = 0;
    for (int slot = 0; slot < e.results().size(); slot++) {
      ItemRef potion = e.results().get(slot);
      if (Brews.carries(Brews.effects(potion), List.of(SPEED, JUMP_BOOST))) {
        potion.data().set(FOOTWORK, use.level());
        e.results().set(slot, potion);
        stamped++;
      }
    }
    return stamped > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  private Footwork active(PlayerRef player) {
    Footwork footwork = runners.get(player.uuid());
    if (footwork != null && footwork.until() < System.currentTimeMillis()) {
      runners.remove(player.uuid(), footwork);
      return null;
    }
    return footwork;
  }

  private record Footwork(int level, boolean roll, long until) {
  }

  @ConfigDescription("Swiftness and Leaping from your stand carry your footwork to whoever drinks them.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of sprint hunger saved at levels 1, 2 and 3.", impact = "Higher values let drinkers run further.")
    double[] hungerSavedByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Level from which a Leaping brew also gives Roll Landing.", impact = "Lower values give rolls sooner.")
    int rollLandingLevel = 2;
    @ConfigDoc(value = "Share of fall damage a crouched landing takes off.", impact = "Higher values soften landings more.")
    double rollLandingShare = 0.5D;
  }
}
