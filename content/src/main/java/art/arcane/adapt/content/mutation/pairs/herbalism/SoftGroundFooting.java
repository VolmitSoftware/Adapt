package art.arcane.adapt.content.mutation.pairs.herbalism;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.api.fx.Particles;
import art.arcane.adapt.api.fx.Sounds;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.adaptation.excavation.ExcavationSoftFall;
import art.arcane.adapt.content.adaptation.herbalism.HerbalismRootedFooting;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.DamageCause;
import art.arcane.adapt.platform.event.entity.EntityDamageEvent;
import art.arcane.adapt.platform.event.player.PlayerQuitEvent;
import art.arcane.adapt.platform.value.Id;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Herbalism leading Excavation, third ability: Rooted Footing also softens falls on sand, gravel, clay, mud and the
 * other soft ground Soft Fall knows, and every fall it softens costs less food.
 */
public final class SoftGroundFooting extends PairAbility<SoftGroundFooting.Config> {
  private final Map<UUID, Integer> foodBefore = new ConcurrentHashMap<>();

  public SoftGroundFooting(MutationSlot slot) {
    super(slot, Config.class, Id.minecraft("sand"));
    requires(HerbalismRootedFooting.ID);
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.pc(byLevel(getConfig().savingByLevel, level), 0), 1);
  }

  @Handle(priority = EventPriority.NORMAL)
  public void before(EntityDamageEvent e) {
    if (e.cause() == DamageCause.FALL && e.entity() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      foodBefore.put(player.uuid(), player.foodLevel());
    }
  }

  @Handle(priority = EventPriority.HIGHEST)
  public void on(EntityDamageEvent e) {
    if (e.cause() != DamageCause.FALL || !(e.entity() instanceof PlayerRef player)) {
      return;
    }
    Integer before = foodBefore.remove(player.uuid());
    if (before == null || getActiveLevel(player) <= 0) {
      return;
    }
    fire(player, null, player.location(), false, new Fall(e, before));
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerQuitEvent e) {
    foodBefore.remove(e.player().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Fall fall = context(Fall.class);
    PlayerRef player = use.player();
    HerbalismRootedFooting footing = PairAbility.owned(HerbalismRootedFooting.ID, HerbalismRootedFooting.class);
    int footingLevel = HerbalismParts.level(HerbalismRootedFooting.ID, player);
    if (fall == null || footing == null || footingLevel <= 0) {
      return Outcome.MISSED;
    }
    double saving = byLevel(getConfig().savingByLevel, use.level());
    int spent = fall.foodBefore() - player.foodLevel();
    if (spent > 0) {
      player.setFoodLevel(Math.min(20, player.foodLevel() + (int) Math.floor(spent * saving)));
      return Outcome.INSTANT;
    }
    Id ground = player.world().blockAt(player.location().add(0D, -1D, 0D)).type();
    EntityDamageEvent e = fall.event();
    if (HerbalismParts.SOIL.contains(ground) || !ExcavationSoftFall.isSoftGround(ground) || e.isCancelled()
        || e.damage() <= 0D || !footing.preferenceEnabled(player, HerbalismRootedFooting.FALL)) {
      return Outcome.MISSED;
    }
    double foodPerDamage = getConfig().foodPerDamage * (1D - saving);
    double cap = e.damage() * footing.getFallAbsorb(footingLevel);
    int usable = Math.min(player.foodLevel(), (int) Math.ceil(cap * foodPerDamage));
    if (usable <= 0 || foodPerDamage <= 0D
        || (footing.preferenceEnabled(player, HerbalismRootedFooting.FOOD_RESERVE) && player.foodLevel() - usable < 8)) {
      return Outcome.MISSED;
    }
    double absorbed = Math.min(cap, usable / foodPerDamage);
    player.setFoodLevel(Math.max(0, player.foodLevel() - usable));
    double left = Math.max(0D, e.damage() - absorbed);
    if (left <= 0.01D) {
      e.setCancelled(true);
    } else {
      e.setDamage(left);
    }
    HerbalismRootedFooting.roots(this, player, player.location(), null, Id.adapt("dustwave"), FxPriority.COMBAT,
        (FxEmitter emitter) -> emitter
            .particle(Particles.POOF, 6, 0, 0.1D, 0, 0.3D, 0.02D)
            .sound(Sounds.BLOCK_SAND_BREAK, 0.5F, 0.8F));
    return Outcome.INSTANT;
  }

  private record Fall(EntityDamageEvent event, int foodBefore) {
  }

  @ConfigDescription("Rooted Footing softens falls on sand, gravel, clay and mud too, and every fall it softens costs less food.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Share of the food a softened fall costs that is saved at levels 1, 2 and 3, from 0 to 1.", impact = "Higher values make falls cheaper.")
    double[] savingByLevel = {0.2D, 0.35D, 0.5D};
    @ConfigDoc(value = "Food per point of fall damage softened before the saving, as Rooted Footing charges.", impact = "Higher values cost more food per fall.")
    double foodPerDamage = 1.8D;
  }
}
