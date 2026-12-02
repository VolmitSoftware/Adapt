package art.arcane.adapt.content.mutation.pairs.crafting;

import art.arcane.adapt.api.config.ConfigDescription;
import art.arcane.adapt.api.config.ConfigDoc;
import art.arcane.adapt.api.content.PlatformNeed;
import art.arcane.adapt.api.content.StatLines;
import art.arcane.adapt.api.mutation.BlockUse;
import art.arcane.adapt.api.mutation.MutationSlot;
import art.arcane.adapt.api.mutation.Outcome;
import art.arcane.adapt.api.text.Format;
import art.arcane.adapt.content.mutation.pairs.PairAbility;
import art.arcane.adapt.platform.entity.EntityRef;
import art.arcane.adapt.platform.entity.LivingRef;
import art.arcane.adapt.platform.entity.PlayerRef;
import art.arcane.adapt.platform.entity.ProjectileRef;
import art.arcane.adapt.platform.event.EventPriority;
import art.arcane.adapt.platform.event.Handle;
import art.arcane.adapt.platform.event.entity.EntityRemoveEvent;
import art.arcane.adapt.platform.event.entity.ProjectileHitEvent;
import art.arcane.adapt.platform.event.entity.ProjectileLaunchEvent;
import art.arcane.adapt.platform.event.inventory.CraftItemEvent;
import art.arcane.adapt.platform.event.player.PlayerInteractEvent;
import art.arcane.adapt.platform.item.ItemRef;
import art.arcane.adapt.platform.value.Box;
import art.arcane.adapt.platform.value.Id;
import art.arcane.adapt.platform.value.Loc;
import art.arcane.adapt.platform.value.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import art.arcane.adapt.api.fx.FxArgs;
import art.arcane.adapt.api.fx.FxCue;
import art.arcane.adapt.api.fx.FxEmitter;
import art.arcane.adapt.api.fx.FxKind;
import art.arcane.adapt.api.fx.FxPriority;
import art.arcane.adapt.content.skill.CraftingDeclarations;

/**
 * Crafting leading Kinetics, second ability: wind charges come off the bench in bigger batches, and the ones you
 * crafted burst wider when thrown.
 */
public final class GustBatch extends PairAbility<GustBatch.Config> {
  private static final Id WIND_CHARGE = Id.minecraft("wind_charge");
  private static final long THROW_WINDOW_MILLIS = 500L;
  private final Map<UUID, Long> throwing = playerState();
  private final Set<UUID> wide = ConcurrentHashMap.newKeySet();

  public GustBatch(MutationSlot slot) {
    super(slot, Config.class, WIND_CHARGE);
    needs(PlatformNeed.item("wind_charge"));
  }

  @Override
  public void addSignatureStats(int level, StatLines v) {
    statLore(v, Format.f(byLevel(getConfig().extraByLevel, level)), 1);
    statLore(v, Format.f(byLevel(getConfig().burstScaleByLevel, level), 1), 2);
  }

  @Override
  public boolean paysOut() {
    return true;
  }

  @Override
  public void unregister() {
    wide.clear();
    super.unregister();
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(CraftItemEvent e) {
    PlayerRef player = e.player();
    if (!WIND_CHARGE.equals(e.currentItem().type()) || !Refunds.takes(e) || Refunds.batch(e) || getActiveLevel(player) <= 0) {
      return;
    }
    int level = getActiveLevel(player);
    ItemRef charges = e.currentItem().copyWithAmount(Math.min(e.currentItem().maxStackSize(),
        e.currentItem().amount() + byLevel(getConfig().extraByLevel, level)));
    Forging.stamp(charges, player);
    e.setCurrentItem(charges);
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(PlayerInteractEvent e) {
    PlayerRef player = e.player();
    if (e.action().isRightClick() && Forging.craftedBy(player.inventory().mainHand(), player)
        && WIND_CHARGE.equals(player.inventory().mainHand().type())) {
      throwing.put(player.uuid(), System.currentTimeMillis() + THROW_WINDOW_MILLIS);
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileLaunchEvent e) {
    ProjectileRef charge = e.projectile();
    if (!WIND_CHARGE.equals(charge.type()) || !(charge.shooter() instanceof PlayerRef player)) {
      return;
    }
    Long until = throwing.remove(player.uuid());
    if (until != null && until >= System.currentTimeMillis()) {
      wide.add(charge.uuid());
    }
  }

  @Handle(priority = EventPriority.MONITOR)
  public void on(ProjectileHitEvent e) {
    ProjectileRef charge = e.projectile();
    if (wide.remove(charge.uuid()) && charge.shooter() instanceof PlayerRef player && getActiveLevel(player) > 0) {
      fire(player, null, charge.location(), false);
    }
  }

  @Handle(priority = EventPriority.MONITOR, ignoreCancelled = false)
  public void on(EntityRemoveEvent e) {
    wide.remove(e.entity().uuid());
  }

  @Override
  public Outcome run(BlockUse use) {
    Loc at = use.center();
    double inner = getConfig().vanillaRadius;
    double outer = inner * byLevel(getConfig().burstScaleByLevel, use.level());
    int pushed = 0;
    for (EntityRef entity : at.world().entitiesIn(Box.around(at.position(), outer, outer, outer),
        (EntityRef candidate) -> candidate instanceof LivingRef)) {
      Vec3 away = entity.location().position().subtract(at.position());
      double distance = away.length();
      if (distance <= inner || distance > outer || distance <= 1.0E-6D) {
        continue;
      }
      entity.setVelocity(entity.velocity().add(away.normalize().multiply(getConfig().push).withY(getConfig().lift)));
      pushed++;
    }
    if (pushed > 0) {
      cue(at, new FxCue(CraftingDeclarations.CUE_GUST_BURST, FxArgs.builder().number("radius", outer).build()),
          FxPriority.COMBAT, FxKind.AESTHETIC, use.player(), (FxEmitter unused) -> {
          });
    }
    return pushed > 0 ? Outcome.INSTANT : Outcome.MISSED;
  }

  @ConfigDescription("Wind charges you craft come in bigger batches and burst wider when thrown.")
  public static class Config extends PairAbility.Config {
    @ConfigDoc(value = "Extra wind charges per craft at levels 1, 2 and 3.", impact = "Higher values make more charges per breeze rod.")
    int[] extraByLevel = {1, 2, 3};
    @ConfigDoc(value = "How much wider a crafted charge bursts at levels 1, 2 and 3.", impact = "Higher values reach farther.")
    double[] burstScaleByLevel = {1.1D, 1.2D, 1.3D};
    @ConfigDoc(value = "Blocks a plain wind charge bursts across; only what lies past it gets the extra push.", impact = "Match the server's wind charge radius.")
    double vanillaRadius = 2.5D;
    @ConfigDoc(value = "Outward push given past the plain burst.", impact = "Higher values throw things farther.")
    double push = 0.8D;
    @ConfigDoc(value = "Upward lift given past the plain burst.", impact = "Higher values throw things higher.")
    double lift = 0.35D;
  }
}
