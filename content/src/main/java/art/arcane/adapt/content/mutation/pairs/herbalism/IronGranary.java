package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.AdaptApi;
import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.input.Subscription;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.golemancy.upgraded.Forgemaster;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismFidelity;
import art.arcane.adapt.content.adaptation.herbalism.blocks.HerbalismFuel;
import art.arcane.adapt.content.adaptation.herbalism.upgraded.IronStomach;
import art.arcane.adapt.content.golem.GolemHandle;
import art.arcane.adapt.content.golem.GolemancyRuntime;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.InventoryRef;
import art.arcane.adapt.platform.entity.MobRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Golemancy, first ability: a share of every hit on your golem is paid in crops from its home chest,
 * a node of yours nearby, or your inventory while you stand close, one crop per few points of damage.
 */
public final class IronGranary extends PairAbility<IronGranary.Config> {
  private static final Id WHEAT = Id.minecraft("wheat");
  private final Map<UUID, Long> emptyUntil = new ConcurrentHashMap<>();
  private Subscription unbind = Subscription.NONE;

  public IronGranary(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("barrel"));
    requires(IronStomach.ID, Forgemaster.ID);
  }

  @Override
  protected void onRuntimeActivated() {
    unbind = GolemancyRuntime.onUnbind((UUID owner, GolemHandle golem) -> emptyUntil.remove(golem.id()));
  }

  @Override
  public void unregister() {
    unbind.cancel();
    emptyUntil.clear();
    super.unregister();
  }

  @Override
  public boolean quietVoice() {
    return true;
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().shareByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.HIGH)
  public void on(EntityDamageEvent e) {
    if (e.isCancelled() || e.damage() <= 0D || !(e.entity() instanceof MobRef body)) {
      return;
    }
    GolemHandle golem = GolemancyRuntime.handle(body).orElse(null);
    PlayerRef owner = golem == null ? null : AdaptApi.platform().host().player(golem.owner());
    if (owner != null && getActiveLevel(owner) > 0) {
      fire(owner, body, body.location(), false, new Hit(e, golem));
    }
  }

  @Override
  public Outcome run(BlockUse use) {
    Hit hit = context(Hit.class);
    if (hit == null) {
      return Outcome.MISSED;
    }
    Config config = getConfig();
    double damage = hit.event().damage();
    double perItem = Math.max(0.1D, config.damagePerItem);
    double share = absorbed(damage, byLevel(config.shareByLevel, use.level()));
    int paid = pay(use.player(), hit.golem(), (int) Math.ceil(share / perItem));
    if (paid <= 0) {
      return Outcome.MISSED;
    }
    double saved = Math.min(share, paid * perItem);
    hit.event().setDamage(damage - saved);
    MobRef body = hit.golem().entity();
    HerbalismFidelity.cue(this, body, "iron_granary", FxArgs.builder().integer("paid", paid).build(),
        FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter fallback) -> fallback
            .particle(Particles.itemCrack(AdaptApi.platform().host().items().create(WHEAT)), Math.min(8, 2 + paid), 0D, 1.2D, 0D, 0.35D, 0.05D)
            .sound(Sounds.BLOCK_CROP_BREAK, 0.35F, 0.9F));
    return Outcome.QUIET;
  }

  /** The part of a {@code damage} hit the granary pays at {@code share}; never the whole hit. */
  static double absorbed(double damage, double share) {
    return damage * Math.max(0D, Math.min(0.95D, share));
  }

  /** Takes up to {@code wanted} crops from the home chest, then a nearby node, then the owner close by; the count taken. */
  private int pay(PlayerRef owner, GolemHandle golem, int wanted) {
    if (wanted <= 0) {
      return 0;
    }
    Config config = getConfig();
    long now = AdaptApi.clock().millis();
    int paid = 0;
    Long empty = emptyUntil.get(golem.id());
    if (empty == null || empty <= now) {
      paid += take(golem.homeInventory(), wanted);
      if (paid < wanted) {
        paid += take(golem.nearestNode(config.nodeRadius), wanted - paid);
      }
      if (paid < wanted) {
        emptyUntil.put(golem.id(), now + config.stockCacheMillis);
      } else {
        emptyUntil.remove(golem.id());
      }
    }
    if (paid < wanted && near(owner, golem.entity(), config.ownerRange)
        && HerbalismFuel.take(owner, this, wanted - paid)) {
      paid = wanted;
    }
    return paid;
  }

  private static int take(@Nullable InventoryRef stock, int amount) {
    return stock == null ? 0 : HerbalismFuel.takeFrom(stock, amount);
  }

  private static boolean near(PlayerRef owner, @Nullable MobRef body, double range) {
    if (body == null) {
      return false;
    }
    Loc at = body.location();
    Loc you = owner.location();
    return at.sameWorld(you) && at.distanceSquared(you) <= range * range;
  }

  private record Hit(EntityDamageEvent event, GolemHandle golem) {
  }

  @ConfigDescription("A share of every hit on your golems is paid in crops from their home chest, a node nearby or your inventory.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of each hit paid in crops at levels 1, 2 and 3, from 0 to 0.95.", impact = "Higher values let golems shrug off more of every hit.")
    double[] shareByLevel = {0.5D, 0.65D, 0.8D};
    @ConfigDoc(value = "Damage one crop item pays for.", impact = "Higher values make the granary last longer.")
    double damagePerItem = 4D;
    @ConfigDoc(value = "Blocks from you a golem may be to draw crops from your inventory.", impact = "Higher values let your own stock cover golems farther off.")
    double ownerRange = 16D;
    @ConfigDoc(value = "Blocks from the golem a node of yours may be to pay when the home chest runs short.", impact = "Higher values let nodes farther off pay.")
    double nodeRadius = 16D;
    @ConfigDoc(value = "Milliseconds a golem whose chest and nodes ran dry skips looking in them again.", impact = "Lower values notice a restock sooner at a little more cost.")
    long stockCacheMillis = 5_000L;
  }
}
