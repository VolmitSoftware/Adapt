package art.arcane.adapt.content.mutation.pairs.herbalism;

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
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismHungryHippo;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageByEntityEvent;
import art.arcane.adapt.platform.event.player.PlayerItemConsumeEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Unarmed, first ability: food eaten past full through Herbalist's Hippo turns into strength in your
 * hands; each point over full adds bare hand damage for a while.
 */
public final class WellFedFists extends PairAbility<WellFedFists.Config> {
  private static final int FULL = 20;
  private static final Map<String, Integer> NUTRITION = Map.ofEntries(
      Map.entry("apple", 4), Map.entry("baked_potato", 5), Map.entry("beetroot", 1), Map.entry("beetroot_soup", 6),
      Map.entry("bread", 5), Map.entry("carrot", 3), Map.entry("chorus_fruit", 4), Map.entry("cooked_chicken", 6),
      Map.entry("cooked_cod", 5), Map.entry("cooked_mutton", 6), Map.entry("cooked_porkchop", 8),
      Map.entry("cooked_rabbit", 5), Map.entry("cooked_salmon", 6), Map.entry("cookie", 2), Map.entry("dried_kelp", 1),
      Map.entry("golden_apple", 4), Map.entry("glow_berries", 2), Map.entry("golden_carrot", 6),
      Map.entry("melon_slice", 2), Map.entry("mushroom_stew", 6), Map.entry("poisonous_potato", 2),
      Map.entry("potato", 1), Map.entry("pufferfish", 1), Map.entry("pumpkin_pie", 8), Map.entry("rabbit_stew", 10),
      Map.entry("beef", 3), Map.entry("chicken", 2), Map.entry("cod", 2), Map.entry("mutton", 2),
      Map.entry("porkchop", 3), Map.entry("salmon", 2), Map.entry("rotten_flesh", 4), Map.entry("spider_eye", 2),
      Map.entry("cooked_beef", 8), Map.entry("suspicious_stew", 6), Map.entry("sweet_berries", 2),
      Map.entry("tropical_fish", 1));
  private final Map<UUID, Charge> charges = new ConcurrentHashMap<>();

  public WellFedFists(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("cooked_beef"));
    requires(HerbalismHungryHippo.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().damagePerPointByLevel, level), 2), 1);
    statLore(v, byLevel(getConfig().maxPointsByLevel, level), 2);
    statLore(v, Format.duration(getConfig().durationMillis, 0), 3);
  }

  @Handle(priority = EventPriority.LOWEST)
  public void on(PlayerItemConsumeEvent e) {
    PlayerRef player = e.player();
    Id food = e.item().type();
    Integer nutrition = food.isMinecraft() ? NUTRITION.get(food.path()) : null;
    if (nutrition == null || getActiveLevel(player) <= 0 || !HerbalismHungryHippo.isFood(food)
        || HerbalismParts.level(HerbalismHungryHippo.ID, player) <= 0) {
      return;
    }
    int overflow = player.foodLevel() + nutrition - FULL;
    if (overflow > 0) {
      fire(player, null, player.location(), false, new Overflow(overflow));
    }
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageByEntityEvent e) {
    if (e.cause() != DamageCause.ENTITY_ATTACK || !(e.damager() instanceof PlayerRef player)) {
      return;
    }
    Charge charge = charges.get(player.uuid());
    ItemRef hand = player.inventory().mainHand();
    if (charge == null || (hand != null && !hand.isEmpty())) {
      return;
    }
    if (System.currentTimeMillis() > charge.until()) {
      release(player, charge);
      return;
    }
    e.setDamage(e.damage() + charge.bonus());
    knuckleFx(player, e.entity());
  }

  /** The knuckles land warm: a soft linen-wrapped thump where the blow meets the body. */
  private void knuckleFx(PlayerRef player, EntityRef victim) {
    Loc contact = FxAnchors.contact(victim, player.location());
    HerbalismFidelity.cue(this, contact, "warm_knuckle", FxArgs.builder().vector("direction", player.location()
            .direction()).build(), FxPriority.COMBAT, FxKind.AESTHETIC, player, (FxEmitter fx) -> fx
        .particle(Particles.CRIT, 3, 0D, 0D, 0D, 0.15D, 0.1D)
        .particle(Particles.WHITE_ASH, 2, 0D, 0D, 0D, 0.15D, 0D));
  }

  private void release(PlayerRef player, Charge charge) {
    if (charges.remove(player.uuid(), charge)) {
      charge.glow().end();
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    Charge charge = charges.remove(e.player().uuid());
    if (charge != null) {
      charge.glow().end();
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Overflow overflow = context(Overflow.class);
    if (overflow == null) {
      return Outcome.MISSED;
    }
    PlayerRef player = use.player();
    int points = Math.min(byLevel(getConfig().maxPointsByLevel, use.level()), overflow.points());
    int ticks = (int) (getConfig().durationMillis / 50L);
    FxAttach glow = Fx.attach(this, player, new FxCue(HerbalismFidelity.cueId("warm_flush"),
        FxArgs.builder().integer("ticks", ticks).build()), FxKind.AESTHETIC, player);
    Charge charge = new Charge(points * byLevel(getConfig().damagePerPointByLevel, use.level()),
        System.currentTimeMillis() + getConfig().durationMillis, glow);
    Charge previous = charges.put(player.uuid(), charge);
    if (previous != null) {
      previous.glow().end();
    }
    AdaptApi.scheduler().runEntity(player, () -> release(player, charge), ticks);
    HerbalismFidelity.cue(this, player.location().add(0D, 1D, 0D), "warm_fists", FxArgs.builder().vector("direction", player.location().direction()).build(), FxPriority.TRANSITION, FxKind.AESTHETIC, player,
        (FxEmitter fx) -> fx
            .particle(Particles.CRIT, 6, 0, 0.3D, 0, 0.3D, 0.05D));
    return Outcome.lasting(player, ticks);
  }

  private record Overflow(int points) {
  }

  private record Charge(double bonus, long until, FxAttach glow) {
  }

  @ConfigDescription("Food eaten past full adds bare hand damage for a while, per point over full.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Bare hand damage added per point eaten past full at levels 1, 2 and 3.", impact = "Higher values make overeating hit harder.")
    double[] damagePerPointByLevel = {0.25D, 0.35D, 0.5D};
    @ConfigDoc(value = "Most points past full that count at levels 1, 2 and 3.", impact = "Higher values raise the damage cap.")
    int[] maxPointsByLevel = {4, 5, 6};
    @ConfigDoc(value = "How long the bonus lasts after the meal, in milliseconds.", impact = "Higher values keep the strength longer.")
    long durationMillis = 20_000L;
  }
}
