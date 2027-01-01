package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.attribute.AdaptAttributeService;
import art.arcane.adapt.api.attribute.Attributes;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.ReceiveCancelledEvents;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.hud.HudStatus;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.api.text.Text;
import art.arcane.adapt.api.text.TextFormat;
import art.arcane.adapt.api.world.UseDebounce;
import art.arcane.adapt.content.adaptation.crafting.CarriedSupply;
import art.arcane.adapt.content.adaptation.crafting.CraftingPairCues;
import art.arcane.adapt.content.adaptation.golemancy.OwnedGolems;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemVitals;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.golem.item.GolemItemKind;
import art.arcane.adapt.content.golem.item.GolemItems;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.content.mutation.signature.PairMessages;
import art.arcane.adapt.platform.entity.AttributeOperation;
import art.arcane.adapt.platform.entity.Hand;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRegainHealthEvent;
import art.arcane.adapt.platform.event.player.InteractAction;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Crafting leading Golemancy, third ability: sneak and right-click the air with the Artificer's Crook to feed iron
 * nuggets to every golem you own nearby. Each one surges for a while: it hits harder and faster, works faster, cannot
 * be knocked back, and heals a share of its health at once.
 */
public final class FuelSurge extends PairAbility<FuelSurge.Config> {
  private static final Id IRON_NUGGET = Id.minecraft("iron_nugget");
  private static final Predicate<ItemRef> NUGGET = (ItemRef item) -> IRON_NUGGET.equals(item.type());
  private static final Id PISTON_EXTEND = Id.minecraft("block.piston.extend");
  private static final String NAME = "crafting_fuel_surge";
  private final Map<UUID, Surge> surging = new ConcurrentHashMap<>();
  private Subscription rate = Subscription.NONE;

  public FuelSurge(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("piston"));
  }

  @Override
  protected void onRuntimeActivated() {
    rate = GolemancyRuntime.workRate(this::workRate);
  }

  @Override
  public void unregister() {
    rate.cancel();
    surging.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.duration(byLevel(getConfig().durationTicksByLevel, level) * 50L, 0), 1);
    statLore(v, Format.pc(byLevel(getConfig().boostByLevel, level), 0), 2);
    statLore(v, getConfig().nuggetsPerGolem, 3);
    statLore(v, Format.duration(cooldownMillis(level), 0), 4);
  }

  /** Runs before the crook opens the roster, which the bound click then leaves shut. Air clicks may arrive cancelled. */
  @LearnerOnly(Actor.PLAYER)
  @Handle(priority = EventPriority.LOW)
  @ReceiveCancelledEvents
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.protectionProbe() || e.action() != InteractAction.RIGHT_CLICK_AIR || e.hand() != Hand.MAIN_HAND
        || !player.isSneaking() || !crook(player.inventory().mainHand()) || getActiveLevel(player) <= 0
        || !UseDebounce.mayUse(e)) {
      return;
    }
    UseDebounce.bound(e);
    e.setCancelled(true);
    fire(player, null, player.location(), false);
  }

  @Override
  public Outcome run(BlockUse use) {
    PlayerRef owner = use.player();
    Config config = getConfig();
    List<GolemHandle> near = OwnedGolems.within(owner, owner.location(), config.radius, (GolemHandle handle) -> true);
    if (near.isEmpty()) {
      HudStatus.show(owner, TextFormat.RED + text(owner, "no_golems"));
      return Outcome.MISSED;
    }
    int per = Math.max(1, config.nuggetsPerGolem);
    int taken = CarriedSupply.take(owner, NUGGET, per * near.size());
    int fed = Math.min(near.size(), taken / per);
    if (taken - fed * per > 0) {
      Refunds.give(owner, IRON_NUGGET, taken - fed * per);
    }
    if (fed == 0) {
      HudStatus.show(owner, TextFormat.RED + Text.key(PairMessages.signatureKey(getSlot()) + ".no_nuggets")
          .with("count", String.valueOf(per)).resolve(owner));
      return Outcome.MISSED;
    }
    int ticks = byLevel(config.durationTicksByLevel, use.level());
    double boost = byLevel(config.boostByLevel, use.level());
    long until = AdaptApi.clock().millis() + ticks * 50L;
    for (GolemHandle golem : near.subList(0, fed)) {
      surging.put(golem.id(), new Surge(until, 1D + boost));
      MobRef body = golem.entity();
      AdaptApi.scheduler().runEntity(body, () -> surge(owner, body, boost, ticks));
    }
    HudStatus.duration(owner.uuid(), this, AdaptApi.clock().millis(), ticks * 50L);
    HudStatus.cooldown(owner, this, cooldownMillis(use.level()));
    return Outcome.QUIET;
  }

  private void surge(PlayerRef owner, MobRef body, double boost, int ticks) {
    if (!body.isValid() || body.isDead()) {
      return;
    }
    AdaptAttributeService attributes = AdaptAttributeService.get();
    attributes.applyTimed(body, NAME, "damage", Attributes.ATTACK_DAMAGE, boost, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    attributes.applyTimed(body, NAME, "speed", Attributes.ATTACK_SPEED, boost, AttributeOperation.ADD_MULTIPLIED_TOTAL, ticks);
    attributes.applyTimed(body, NAME, "footing", Attributes.KNOCKBACK_RESISTANCE, 1D, AttributeOperation.ADD_VALUE, ticks);
    GolemVitals.heal(body, GolemVitals.maxHealth(body) * getConfig().healShare, EntityRegainHealthEvent.Reason.MAGIC);
    cue(body, new FxCue(CraftingPairCues.FUEL_SURGE, FxArgs.builder().integer("ticks", ticks).number("boost", boost).build()),
        FxPriority.COMBAT, FxKind.AESTHETIC, owner,
        (FxEmitter fx) -> fx.particle(Particles.CLOUD, getConfig().fallbackPuffs, 0.4D, 0.8D, 0.4D, 0.05D, 0.02D)
            .burst(Particles.ELECTRIC_SPARK, getConfig().fallbackPuffs, 0.5D)
            .sound(PISTON_EXTEND, 0.9F, 0.8F + (float) (0.4D * boost)));
  }

  /** The surge's work speed for {@code golem}; 1 outside a surge. */
  double workRate(GolemHandle golem) {
    Surge surge = surging.get(golem.id());
    if (surge == null) {
      return 1D;
    }
    if (AdaptApi.clock().millis() >= surge.until()) {
      surging.remove(golem.id(), surge);
      return 1D;
    }
    return surge.rate();
  }

  private static boolean crook(@Nullable ItemRef item) {
    return item != null && !item.isEmpty() && GolemItems.kindOf(item).filter((GolemItemKind kind) -> kind == GolemItemKind.CROOK).isPresent();
  }

  private String text(PlayerRef player, String key) {
    return Text.key(PairMessages.signatureKey(getSlot()) + "." + key).resolve(player);
  }

  private record Surge(long until, double rate) {
  }

  @ConfigDescription("Sneak and right-click the air with the Artificer's Crook to feed iron nuggets to your golems nearby: each surges for a while, faster, harder-hitting, unshakable and partly healed.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Blocks from you a golem may stand to surge.", impact = "Higher values reach golems farther away.")
    double radius = 16D;
    @ConfigDoc(value = "Iron nuggets each golem costs, from your inventory and then your backpacks.", impact = "Lower values make surges cheaper.")
    int nuggetsPerGolem = 2;
    @ConfigDoc(value = "Ticks a surge lasts at levels 1, 2 and 3.", impact = "Higher values keep golems surging longer.")
    int[] durationTicksByLevel = {200, 300, 400};
    @ConfigDoc(value = "Extra attack damage, attack speed and work speed as a share at levels 1, 2 and 3; 1 doubles them.", impact = "Higher values make surging golems stronger.")
    double[] boostByLevel = {0.6D, 0.8D, 1.0D};
    @ConfigDoc(value = "Share of its maximum health a golem heals when its surge starts.", impact = "Higher values heal more.")
    double healShare = 0.2D;
    @ConfigDoc(value = "Steam puffs drawn per golem for players without the Adapt client.", impact = "Higher values draw more steam.")
    int fallbackPuffs = 8;

    public Config() {
      cooldownMillisByLevel = new long[] {60_000L, 45_000L, 30_000L};
    }
  }
}
